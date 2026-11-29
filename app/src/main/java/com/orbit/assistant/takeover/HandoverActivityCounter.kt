package com.orbit.assistant.takeover

import android.view.Display
import android.view.accessibility.AccessibilityEvent

/** \u4ea4\u56de\u90a3\u4e00\u523b\u7528\u6237\u5728\u4e3b\u5c4f\u4e0a\u505a\u8fc7\u7684\u4e8b:\u64cd\u4f5c\u6b21\u6570\u548c\u505c\u5728\u54ea\u4e2a\u9875\u9762(\u53d6\u4e0d\u5230\u4e3a null)\u3002[url] \u662f\u7f51\u9875\u63a5\u7ba1\u4ea4\u56de\u65f6\u7684\u6700\u7ec8\u5730\u5740,App \u63a5\u7ba1\u4e3a null\u3002 */
data class HandoverActivity(val inputCount: Int, val stoppedAt: String?, val url: String? = null)

/**
 * \u63a5\u7ba1\u671f\u95f4\u6570\u7528\u6237\u5728\u4e3b\u5c4f\u4e0a\u5bf9 [packageName] \u7684\u70b9\u51fb\u3001\u8f93\u5165\u3001\u6eda\u52a8\u6b21\u6570;\u4e00\u6b21\u6ed1\u52a8\u4f1a\u8fde\u7740\u53d1\u5f88\u591a\u6eda\u52a8\u4e8b\u4ef6,
 * \u95f4\u9694\u4e0d\u5230 [MERGE_MS] \u7684\u7b97\u540c\u4e00\u6b21;\u540c\u4e00\u4e2a\u8f93\u5165\u6846\u8fde\u7740\u7684\u6587\u5b57\u53d8\u5316\u540c\u7406\u3002\u4e00\u4e32\u8fde\u53d1\u6700\u957f\u7b97 [BURST_CAP_MS],
 * \u8d85\u8fc7\u7684\u90e8\u5206\u53e6\u7b97\u4e00\u6b21,\u514d\u5f97\u957f\u65f6\u95f4\u6ed1\u52a8\u6216\u6253\u5b57\u53ea\u8bb0 1 \u6b21\u3002\u987a\u5e26\u8bb0\u4e0b\u8be5\u5305\u6700\u8fd1\u4e00\u6b21\u5207\u5230\u7684 Activity \u7b80\u540d,\u53d6\u4e0d\u5230\u9875\u9762\u6807\u9898\u65f6\u7528\u3002
 * \u4e8b\u4ef6\u6765\u81ea\u65e0\u969c\u788d\u56de\u8c03\u6240\u5728\u7684\u534f\u7a0b,\u8bfb\u6570\u6765\u81ea\u4ea4\u56de\u7684\u534f\u7a0b,\u6240\u4ee5\u52a0\u9501\u3002
 */
class HandoverActivityCounter(val packageName: String) {
    private var count = 0
    private var scrollBurst: Burst? = null
    private var typingBurst: Burst? = null
    private var typingSource: Any? = null
    private var activity: String? = null

    val inputCount: Int @Synchronized get() = count
    val lastActivity: String? @Synchronized get() = activity

    @Synchronized
    fun onEvent(displayId: Int, eventPackage: CharSequence?, eventType: Int, className: CharSequence?, timeMs: Long, source: Any? = null) {
        if (displayId != Display.DEFAULT_DISPLAY || eventPackage?.toString() != packageName) return
        when (eventType) {
            AccessibilityEvent.TYPE_VIEW_CLICKED -> count++
            AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED -> {
                // \u6362\u4e86\u8f93\u5165\u6846\u5c31\u662f\u65b0\u7684\u4e00\u6b21
                if (typingSource != source) typingBurst = null
                typingSource = source
                typingBurst = advance(typingBurst, timeMs)
            }
            AccessibilityEvent.TYPE_VIEW_SCROLLED -> scrollBurst = advance(scrollBurst, timeMs)
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ->
                className?.toString()?.substringAfterLast('.')?.takeIf { it.isNotEmpty() }?.let { activity = it }
        }
    }

    private class Burst(val startAt: Long, var lastAt: Long)

    private fun advance(burst: Burst?, timeMs: Long): Burst {
        if (burst != null && timeMs - burst.lastAt < MERGE_MS && timeMs - burst.startAt < BURST_CAP_MS) {
            burst.lastAt = timeMs
            return burst
        }
        count++
        return Burst(timeMs, timeMs)
    }

    companion object {
        const val MERGE_MS = 1_000L
        const val BURST_CAP_MS = 5_000L
    }
}

/**
 * \u300c\u505c\u5728\u54ea\u300d:\u7a97\u53e3\u6807\u9898\u5e38\u5e38\u53ea\u662f App \u540d,\u8fd9\u65f6\u7528\u9875\u9762(Activity)\u7b80\u540d,\u4e24\u6837\u90fd\u6709\u4e14\u4e0d\u540c\u624d\u62fc\u5728\u4e00\u8d77;
 * \u6807\u9898\u53d6\u4e0d\u5230\u5c31\u7528\u9875\u9762\u7b80\u540d\u3002
 */
fun stoppedAt(title: String?, appLabel: String?, activity: String?): String? {
    val t = title?.takeIf { it.isNotBlank() }
    if (t == null || t == appLabel) return activity ?: t
    return t
}
