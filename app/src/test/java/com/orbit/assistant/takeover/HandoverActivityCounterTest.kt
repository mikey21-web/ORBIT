package com.orbit.assistant.takeover

import android.view.accessibility.AccessibilityEvent.TYPE_VIEW_CLICKED
import android.view.accessibility.AccessibilityEvent.TYPE_VIEW_FOCUSED
import android.view.accessibility.AccessibilityEvent.TYPE_VIEW_SCROLLED
import android.view.accessibility.AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED
import android.view.accessibility.AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HandoverActivityCounterTest {
    private val counter = HandoverActivityCounter("a.app")

    @Test
    fun countsOnlyMainDisplayTargetPackage() {
        counter.onEvent(0, "a.app", TYPE_VIEW_CLICKED, null, 100)
        counter.onEvent(0, "a.app", TYPE_VIEW_TEXT_CHANGED, null, 200)
        counter.onEvent(0, "a.app", TYPE_VIEW_TEXT_CHANGED, null, 2_300)
        // \u522b\u7684\u5c4f\u3001\u522b\u7684\u5305\u3001\u4e0d\u7b97\u64cd\u4f5c\u7684\u4e8b\u4ef6\u90fd\u4e0d\u8ba1
        counter.onEvent(9, "a.app", TYPE_VIEW_CLICKED, null, 400)
        counter.onEvent(0, "other.app", TYPE_VIEW_CLICKED, null, 500)
        counter.onEvent(0, "a.app", TYPE_VIEW_FOCUSED, null, 600)
        counter.onEvent(0, null, TYPE_VIEW_CLICKED, null, 700)
        assertEquals(3, counter.inputCount)
    }

    @Test
    fun mergesScrollBursts() {
        // \u4e00\u6b21\u6ed1\u52a8\u8fde\u7740\u53d1\u5f88\u591a\u6eda\u52a8\u4e8b\u4ef6,\u95f4\u9694\u4e0d\u5230 1 \u79d2\u7684\u7b97\u540c\u4e00\u6b21
        listOf(1_000L, 1_100, 1_300, 1_900, 2_800).forEach { counter.onEvent(0, "a.app", TYPE_VIEW_SCROLLED, null, it) }
        assertEquals(1, counter.inputCount)
        counter.onEvent(0, "a.app", TYPE_VIEW_SCROLLED, null, 4_000)
        counter.onEvent(0, "a.app", TYPE_VIEW_SCROLLED, null, 4_200)
        assertEquals(2, counter.inputCount)
        // \u70b9\u51fb\u4e0d\u53d7\u6eda\u52a8\u5408\u5e76\u5f71\u54cd
        counter.onEvent(0, "a.app", TYPE_VIEW_CLICKED, null, 4_300)
        assertEquals(3, counter.inputCount)
    }

    @Test
    fun mergesTypingInSameFieldButNotAcrossFields() {
        listOf(1_000L, 1_300, 1_900).forEach { counter.onEvent(0, "a.app", TYPE_VIEW_TEXT_CHANGED, null, it, "f1") }
        assertEquals(1, counter.inputCount)
        counter.onEvent(0, "a.app", TYPE_VIEW_TEXT_CHANGED, null, 2_000, "f2")
        assertEquals(2, counter.inputCount)
        counter.onEvent(0, "a.app", TYPE_VIEW_TEXT_CHANGED, null, 5_000, "f2")
        assertEquals(3, counter.inputCount)
    }

    @Test
    fun longBurstCountsMoreThanOnce() {
        // \u6bcf 0.5 \u79d2\u4e00\u4e2a\u6eda\u52a8\u4e8b\u4ef6\u6301\u7eed 12 \u79d2:\u6bcf 5 \u79d2\u5c01\u9876\u4e00\u6b21 -> 3 \u6b21
        (0..24).forEach { counter.onEvent(0, "a.app", TYPE_VIEW_SCROLLED, null, 1_000L + it * 500) }
        assertEquals(3, counter.inputCount)
    }

    @Test
    fun stoppedAtPrefersActivityWhenTitleIsJustTheAppLabel() {
        assertEquals("PayActivity", stoppedAt("\u5fae\u4fe1", "\u5fae\u4fe1", "PayActivity"))
        assertEquals("PayActivity", stoppedAt("  ", "\u5fae\u4fe1", "PayActivity"))
        assertEquals("\u6536\u94f6\u53f0", stoppedAt("\u6536\u94f6\u53f0", "\u5fae\u4fe1", "PayActivity"))
        assertEquals("\u5fae\u4fe1", stoppedAt("\u5fae\u4fe1", "\u5fae\u4fe1", null))
        assertNull(stoppedAt(null, "\u5fae\u4fe1", null))
    }

    @Test
    fun remembersLastActivitySimpleName() {
        assertNull(counter.lastActivity)
        counter.onEvent(0, "a.app", TYPE_WINDOW_STATE_CHANGED, "a.app.pay.PayActivity", 100)
        // \u522b\u7684\u5305\u3001\u522b\u7684\u5c4f\u4e0d\u8986\u76d6
        counter.onEvent(0, "other.app", TYPE_WINDOW_STATE_CHANGED, "o.MainActivity", 200)
        counter.onEvent(9, "a.app", TYPE_WINDOW_STATE_CHANGED, "a.app.OtherActivity", 300)
        assertEquals("PayActivity", counter.lastActivity)
        assertEquals(0, counter.inputCount)
    }
}
