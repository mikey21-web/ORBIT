package com.orbit.assistant.cap.phone.a11y

import android.graphics.Rect
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.FrameLayout
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** \u6d6e\u5c42\u7a97\u53e3\u6839\u4e0a\u7684\u62d6\u52a8:\u53ea\u6709\u6309\u5728\u628a\u624b\u91cc\u624d\u62d6,\u62d6\u52a8\u65f6\u91cc\u9762\u7684\u6309\u94ae\u6536\u5230\u53d6\u6d88\u3001\u4e0d\u7b97\u70b9\u6309;\u628a\u624b\u5916\u7684\u6ed1\u52a8\u4ea4\u7ed9\u91cc\u9762\u7684\u5185\u5bb9\u3002 */
@RunWith(AndroidJUnit4::class)
class OverlayFrameDragTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val calls = mutableListOf<String>()
    private val drag = object : OverlayDrag {
        override fun start() { calls += "start" }
        override fun move(dx: Float, dy: Float) = Unit
        override fun end(dx: Float, dy: Float) { calls += "end" }
    }

    /** \u91cc\u9762\u7684\u5185\u5bb9(\u50cf\u5361\u7247\u4e0a\u7684\u6536\u8d77\u6309\u94ae\u548c\u80fd\u6eda\u7684\u6765\u56de):\u8bb0\u4e0b\u6536\u5230\u7684\u6309\u4e0b\u3001\u62ac\u8d77\u548c\u53d6\u6d88\u3002 */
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

    /** 400×800 \u7684\u7a97\u53e3,\u6574\u5757\u90fd\u662f\u5185\u5bb9\u3002 */
    private fun frame(handle: Rect?): OverlayFrame = OverlayFrame(context).apply {
        addView(Content(), FrameLayout.LayoutParams(400, 800))
        measure(View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY))
        layout(0, 0, 400, 800)
        drag = this@OverlayFrameDragTest.drag
        this.handle = handle
    }

    private fun OverlayFrame.gesture(x: Float, y: Float, dy: Float) {
        val t = SystemClock.uptimeMillis()
        fun ev(action: Int, yy: Float) = MotionEvent.obtain(t, t, action, x, yy, 0).also { dispatchTouchEvent(it); it.recycle() }
        ev(MotionEvent.ACTION_DOWN, y)
        ev(MotionEvent.ACTION_MOVE, y + dy / 2)
        ev(MotionEvent.ACTION_MOVE, y + dy)
        ev(MotionEvent.ACTION_UP, y + dy)
    }

    private val far get() = ViewConfiguration.get(context).scaledTouchSlop * 4f

    @Test fun dragInTheHandleMovesAndNeverClicks() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            frame(Rect(0, 0, 400, 60)).gesture(200f, 30f, far)
        }
        // \u79fb\u8fc7\u9608\u503c:\u5f00\u59cb\u62d6,\u91cc\u9762\u6536\u5230\u53d6\u6d88(\u4e0d\u4f1a\u5f53\u6210\u70b9\u6309),\u62ac\u8d77\u53ea\u7ed3\u675f\u62d6\u52a8
        assertEquals(listOf("down", "start", "cancel", "end"), calls)
    }

    @Test fun swipeOutsideTheHandleIsLeftToTheContent() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            frame(Rect(0, 0, 400, 60)).gesture(200f, 400f, far)
        }
        // \u6ca1\u6709\u62d6\u52a8;\u6574\u4e32\u89e6\u6478\u90fd\u4ea4\u7ed9\u4e86\u91cc\u9762\u7684\u5185\u5bb9(\u4f8b\u5982\u6eda\u52a8)
        assertEquals(listOf("down", "up"), calls)
    }

    @Test fun tapInTheHandleStillClicks() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            frame(Rect(0, 0, 400, 60)).gesture(200f, 30f, 0f)
        }
        assertEquals(listOf("down", "up"), calls)
    }

    @Test fun emptyHandleMeansNoDrag() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            frame(Rect()).gesture(200f, 30f, far)
        }
        assertEquals(listOf("down", "up"), calls)
    }
}
