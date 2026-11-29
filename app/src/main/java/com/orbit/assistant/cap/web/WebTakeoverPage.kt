package com.orbit.assistant.cap.web

import com.orbit.assistant.R
import com.orbit.assistant.i18n.tr
import com.orbit.assistant.i18n.AppLanguage
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Rect
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import com.orbit.assistant.web.WebTakeoverActivity

/**
 * \u7f51\u9875\u63a5\u7ba1\u754c\u9762:\u4e3b\u5c4f\u5168\u5c4f,\u9876\u90e8\u4e00\u6761\u300cOrbit \u5728\u7b49\u4f60:<\u539f\u56e0>\u300d\u548c\u6309\u94ae,\u4e0b\u9762\u662f**\u540c\u4e00\u4e2a** WebView(\u4ece\u540e\u53f0\u5bbf\u4e3b\u632a\u8fc7\u6765)\u3002
 * \u4efb\u52a1\u63a5\u7ba1:\u300c\u5904\u7406\u597d\u4e86\u300d\u300c\u6211\u81ea\u5df1\u505a\u5b8c\u4e86\u300d\u300c\u53d6\u6d88\u4efb\u52a1\u300d;\u7cfb\u7edf\u8fd4\u56de\u952e = \u5148\u653e\u7740(\u4efb\u52a1\u4ecd\u5728\u7b49\u5f85\u63a5\u7ba1,\u901a\u77e5\u8fd8\u5728)\u3002
 * \u8bbe\u7f6e\u9875\u767b\u5f55:\u53ea\u6709\u300c\u5b8c\u6210\u300d,\u8fd4\u56de\u952e\u76f4\u63a5\u5173\u6389\u3002
 * \u63a5\u7ba1\u7ed3\u675f([WebHandover.end])\u65f6\u754c\u9762\u81ea\u5df1\u5173\u6389,\u89c6\u56fe\u653e\u56de\u540e\u53f0\u5bbf\u4e3b\u3002
 */
open class WebTakeoverPage : Activity() {
    private var session: WebHandover.Session? = null
    private lateinit var container: FrameLayout
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val ticker = Handler(Looper.getMainLooper())
    private val pageRect = Rect()

    private val recordPage = object : Runnable {
        override fun run() {
            record()
            ticker.postDelayed(this, RECORD_INTERVAL_MS)
        }
    }

    // \u5b89\u5353 12 \u53ca\u4ee5\u524d\u5957\u4e0a App \u91cc\u9009\u7684\u8bed\u8a00;13 \u8d77\u7cfb\u7edf\u81ea\u5df1\u5957
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLanguage.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val s = WebHandover.session.value
        if (s == null || s.tab.crashed) {
            finish()
            return
        }
        session = s
        container = FrameLayout(this)
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.WHITE)
            fitsSystemWindows = true
            addView(header(s), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            addView(container, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        })
        // \u540c\u4e00\u4e2a WebView:\u4ece\u540e\u53f0\u5bbf\u4e3b\u6458\u4e0b,\u653e\u8fdb\u672c\u754c\u9762
        val view = s.tab.view
        (view.parent as? ViewGroup)?.removeView(view)
        container.addView(view, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        view.requestFocus()
        ticker.post(recordPage)
        // \u63a5\u7ba1\u5728\u522b\u5904\u7ed3\u675f\u4e86(\u901a\u77e5\u6309\u94ae\u3001\u8d85\u65f6\u3001\u53d6\u6d88):\u5173\u6389\u672c\u754c\u9762,\u89c6\u56fe\u7531 WebHandover \u653e\u56de
        scope.launch {
            WebHandover.session.collect { now -> if (now !== s) leave() }
        }
    }

    private fun header(s: WebHandover.Session): LinearLayout {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(10), dp(16), dp(8))
            setBackgroundColor(Color.rgb(242, 242, 247))
        }
        bar.addView(TextView(this).apply {
            text = if (s.loginMode) tr(R.string.web_takeover_login) else tr(R.string.web_takeover_waiting, reasonLabel(s.reason))
            textSize = 15f
            setTextColor(Color.BLACK)
        })
        s.message?.takeIf { it.isNotBlank() }?.let { m ->
            bar.addView(TextView(this).apply {
                text = m
                textSize = 13f
                setTextColor(Color.DKGRAY)
            })
        }
        val buttons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
        }
        fun add(label: String, action: WebHandover.Action) = buttons.addView(Button(this).apply {
            text = label
            isAllCaps = false
            setOnClickListener { act(action) }
        })
        if (s.loginMode) {
            add(tr(R.string.done), WebHandover.Action.Done)
        } else {
            add(tr(R.string.action_hand_back), WebHandover.Action.HandBack)
            add(tr(R.string.action_finished_myself), WebHandover.Action.FinishedMyself)
            add(tr(R.string.action_cancel_task), WebHandover.Action.Cancel)
        }
        bar.addView(buttons)
        return bar
    }

    private fun act(action: WebHandover.Action) {
        val s = session ?: return
        record()
        s.onAction(action)
    }

    // \u7528\u6237\u5bf9\u9875\u9762\u7684\u6bcf\u4e00\u4e0b\u89e6\u6478(\u6309\u4e0b)\u548c\u6309\u952e\u90fd\u8bb0\u4e00\u6b21;\u70b9\u9876\u90e8\u6309\u94ae\u4e0d\u7b97
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        val s = session
        if (s != null && ev.actionMasked == MotionEvent.ACTION_DOWN && ::container.isInitialized) {
            container.getGlobalVisibleRect(pageRect)
            if (pageRect.contains(ev.rawX.toInt(), ev.rawY.toInt())) s.inputs++
        }
        return super.dispatchTouchEvent(ev)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val s = session
        if (s != null && event.action == KeyEvent.ACTION_DOWN && event.keyCode != KeyEvent.KEYCODE_BACK && event.repeatCount == 0) s.inputs++
        return super.dispatchKeyEvent(event)
    }

    /** \u7cfb\u7edf\u8fd4\u56de\u952e:\u4efb\u52a1\u63a5\u7ba1 = \u5148\u653e\u7740;\u8bbe\u7f6e\u9875\u767b\u5f55 = \u5173\u6389\u3002 */
    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        val s = session ?: return super.onBackPressed()
        record()
        if (s.loginMode) s.onAction(WebHandover.Action.Cancel) else s.onAction(WebHandover.Action.PutAside)
    }

    private fun record() {
        val s = session ?: return
        s.url = s.tab.view.url ?: s.url
        s.title = s.tab.view.title?.takeIf { it.isNotBlank() } ?: s.title
    }

    private fun leave() {
        if (isFinishing) return
        record()
        finish()
    }

    override fun onDestroy() {
        ticker.removeCallbacks(recordPage)
        scope.cancel()
        // \u89c6\u56fe\u4e0d\u80fd\u968f\u672c\u754c\u9762\u4e00\u8d77\u9500\u6bc1:\u5148\u6458\u4e0b,\u7531 WebHandover \u653e\u56de\u540e\u53f0\u5bbf\u4e3b
        if (::container.isInitialized) container.removeAllViews()
        // \u754c\u9762\u88ab\u5212\u6389\u3001\u800c\u63a5\u7ba1\u8fd8\u6ca1\u7ed3\u675f:\u4efb\u52a1\u63a5\u7ba1\u6309\u300c\u5148\u653e\u7740\u300d\u5904\u7406,\u8bbe\u7f6e\u9875\u767b\u5f55\u76f4\u63a5\u7ed3\u675f
        session?.let { s ->
            if (WebHandover.session.value === s && isFinishing && !isChangingConfigurations) {
                if (s.loginMode) WebHandover.end() else s.onAction(WebHandover.Action.PutAside)
            }
        }
        super.onDestroy()
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    companion object {
        private const val RECORD_INTERVAL_MS = 1_000L

        fun intent(context: Context): Intent =
            Intent(context, WebTakeoverActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)

        private fun reasonLabel(reason: String?) = when (reason) {
            "login" -> tr(R.string.takeover_reason_login)
            "captcha" -> tr(R.string.takeover_reason_captcha)
            "access_blocked" -> tr(R.string.web_reason_security)
            "payment" -> tr(R.string.takeover_reason_payment)
            "decision" -> tr(R.string.takeover_reason_decision)
            else -> tr(R.string.takeover_title)
        }
    }
}
