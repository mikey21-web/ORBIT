package com.orbit.assistant.cap.phone.a11y

import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** \u6d6e\u5c42\u7a97\u53e3\u6839\u4e0a\u7684\u957f\u6309:\u6309\u7740\u4e0d\u52a8\u5230\u70b9\u4ea4\u7ed9\u957f\u6309,\u91cc\u9762\u7684\u6309\u94ae\u6536\u5230\u53d6\u6d88;\u957f\u6309\u4e2d\u9014\u88ab\u62ff\u6389\u65f6\u901a\u77e5\u53d6\u6d88,\u4e4b\u540e\u62ac\u8d77\u4e0d\u518d\u7b97\u6570\u3002 */
@RunWith(AndroidJUnit4::class)
class OverlayFrameHoldTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val calls = mutableListOf<String>()
    private val hold = object : OverlayHold {
        override fun start(rawX: Float, rawY: Float) { calls += "hold-start" }
        override fun move(rawX: Float, rawY: Float) = Unit
        override fun end(rawX: Float, rawY: Float) { calls += "hold-end" }
        override fun cancel() { calls += "hold-cancel" }
    }

    private inner class Content : View(context) {
        override fun onTouchEvent(e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> calls += "down"
                MotionEvent.ACTION_UP -> calls += "up"
                MotionEvent.ACTION_CANCEL -> calls += "cancel"
            }
            return true
        }
    }

    private lateinit var frame: OverlayFrame
    private val downAt = SystemClock.uptimeMillis()

    private fun ev(action: Int) = MotionEvent.obtain(downAt, SystemClock.uptimeMillis(), action, 50f, 50f, 0)
        .also { frame.dispatchTouchEvent(it); it.recycle() }

    /** \u6309\u4e0b,\u7b49\u8fc7\u957f\u6309\u7684\u65f6\u9650(\u4e3b\u7ebf\u7a0b\u7a7a\u7740,\u8ba1\u65f6\u80fd\u5230)\u3002 */
    private fun pressAndWait() {
        instrumentation.runOnMainSync {
            frame = OverlayFrame(context).apply {
                addView(Content(), FrameLayout.LayoutParams(100, 100))
                measure(View.MeasureSpec.makeMeasureSpec(100, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(100, View.MeasureSpec.EXACTLY))
                layout(0, 0, 100, 100)
                setHold(hold, HOLD_MS)
            }
            ev(MotionEvent.ACTION_DOWN)
        }
        Thread.sleep(HOLD_MS * 4)
        instrumentation.waitForIdleSync()
    }

    @Test fun stillPressBecomesHoldAndUpEndsIt() {
        pressAndWait()
        instrumentation.runOnMainSync { ev(MotionEvent.ACTION_UP) }
        assertEquals(listOf("down", "cancel", "hold-start", "hold-end"), calls)
    }

    @Test fun clearingTheHoldMidGestureCancelsItAndALaterUpDoesNothing() {
        pressAndWait()
        instrumentation.runOnMainSync {
            frame.setHold(null, HOLD_MS)
            ev(MotionEvent.ACTION_UP)
        }
        assertEquals(listOf("down", "cancel", "hold-start", "hold-cancel"), calls)
    }

    @Test fun replacingTheHoldMidGestureCancelsTheOldOne() {
        pressAndWait()
        val other = mutableListOf<String>()
        instrumentation.runOnMainSync {
            frame.setHold(object : OverlayHold {
                override fun start(rawX: Float, rawY: Float) { other += "start" }
                override fun move(rawX: Float, rawY: Float) = Unit
                override fun end(rawX: Float, rawY: Float) { other += "end" }
                override fun cancel() { other += "cancel" }
            }, HOLD_MS)
            ev(MotionEvent.ACTION_UP)
        }
        assertEquals(listOf("down", "cancel", "hold-start", "hold-cancel"), calls)
        assertEquals(emptyList<String>(), other)
    }

    @Test fun settingTheSameHoldAgainKeepsTheGesture() {
        pressAndWait()
        instrumentation.runOnMainSync {
            // \u6bcf\u6b21\u91cd\u753b\u90fd\u4f1a\u518d\u88c5\u4e00\u6b21\u540c\u4e00\u4e2a\u957f\u6309:\u4e0d\u8be5\u6253\u65ad\u6b63\u5728\u8fdb\u884c\u7684\u8fd9\u4e00\u6b21
            frame.setHold(hold, HOLD_MS)
            ev(MotionEvent.ACTION_UP)
        }
        assertEquals(listOf("down", "cancel", "hold-start", "hold-end"), calls)
    }

    private companion object {
        const val HOLD_MS = 60L
    }
}
