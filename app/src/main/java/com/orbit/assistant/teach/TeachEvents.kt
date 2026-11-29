package com.orbit.assistant.teach

import android.view.accessibility.AccessibilityEvent
import com.orbit.assistant.core.learn.teach.TeachEventKind
import com.orbit.assistant.core.learn.teach.TeachObservation

/** \u628a\u4e00\u6b21\u65e0\u969c\u788d\u4e8b\u4ef6\u6284\u6210\u7eaf\u6570\u636e\u3002\u4e0d\u4fdd\u7559\u8282\u70b9\uff0c\u4e5f\u4e0d\u5728\u8fd9\u91cc\u5199\u65e5\u5fd7\u3002 */
object TeachEvents {
    fun capture(event: AccessibilityEvent, displayId: Int): TeachObservation? {
        val kind = when (event.eventType) {
            AccessibilityEvent.TYPE_VIEW_CLICKED -> TeachEventKind.Click
            AccessibilityEvent.TYPE_VIEW_LONG_CLICKED -> TeachEventKind.LongClick
            AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED -> TeachEventKind.Text
            AccessibilityEvent.TYPE_VIEW_SCROLLED -> TeachEventKind.Scroll
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> TeachEventKind.Window
            else -> return null
        }
        val source = try {
            event.source
        } catch (e: Exception) {
            null
        }
        return try {
            val password = event.isPassword || source?.isPassword == true
            val raw = if (password) null else event.text?.joinToString(" ")?.take(200)?.takeIf { it.isNotBlank() }
            TeachObservation(
                atMs = event.eventTime,
                kind = kind,
                packageName = event.packageName?.toString(),
                className = if (password) null else (source?.className ?: event.className)?.toString(),
                title = if (kind == TeachEventKind.Window) raw else null,
                text = raw,
                description = if (password) null else (source?.contentDescription ?: event.contentDescription)?.toString(),
                viewId = if (password) null else source?.viewIdResourceName,
                password = password,
                displayId = displayId,
            )
        } finally {
            try {
                source?.recycle()
            } catch (e: Exception) {
                // \u8282\u70b9\u5df2\u7ecf\u56de\u6536
            }
        }
    }
}
