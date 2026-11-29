package com.orbit.assistant.selfcheck

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Display
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.view.View
import com.orbit.assistant.R
import com.orbit.assistant.i18n.AppLanguage
import com.orbit.assistant.i18n.tr
import com.orbit.assistant.cap.phone.shell.SystemIntents
import java.lang.ref.WeakReference

/**
 * \u517c\u5bb9\u6027\u81ea\u68c0\u5728 Orbit \u865a\u62df\u5c4f\u4e0a\u64cd\u4f5c\u7684\u90a3\u4e00\u9875:\u4e00\u4e2a\u8ba1\u6570\u6309\u94ae\u3001\u4e00\u4e2a\u8f93\u5165\u6846\u3001\u4e00\u5217\u80fd\u6eda\u52a8\u7684\u884c\u3001\u4e00\u884c\u4e00\u76f4\u5728\u8df3\u7684\u6570\u5b57\u548c\u4e00\u6761\u6765\u56de\u53d8\u8272\u7684\u6a2a\u6761
 * (\u753b\u9762\u4e00\u76f4\u5728\u53d8,\u597d\u770b\u51fa\u865a\u62df\u5c4f\u4f1a\u4e0d\u4f1a\u8fc7\u51e0\u79d2\u5c31\u4e0d\u52a8\u4e86)\u3002\u9875\u9762\u4e0a\u5199\u660e\u8fd9\u662f Orbit \u81ea\u5df1\u7684\u6d4b\u8bd5\u9875\u3002
 *
 * \u6e05\u5355\u91cc\u5bfc\u51fa,\u4f46\u8981\u6c42\u8c03\u7528\u65b9\u6301\u6709 INTERACT_ACROSS_USERS_FULL(shell \u548c\u7cfb\u7edf\u6709,\u666e\u901a App \u62ff\u4e0d\u5230),\u6ca1\u6709 intent-filter:
 * \u53ea\u7531\u5185\u7f6e\u52a9\u624b\u4ee5 shell \u8eab\u4efd\u6309\u7ec4\u4ef6\u540d\u6253\u5f00\u5230 Orbit \u7684\u5c4f\u4e0a(\u89c1 [intent])\u3002
 * \u4e07\u4e00\u5f00\u5230\u4e86\u4e3b\u5c4f(\u5c4f\u53f7\u662f 0),\u9a6c\u4e0a\u5173\u6389,\u4e0d\u6253\u6270\u7528\u6237\u3002\u63a7\u4ef6\u7528\u666e\u901a\u7684 View \u548c\u8d44\u6e90 id;
 * \u6587\u5b57\u6309 App \u8bed\u8a00\u53d6([tr]),\u81ea\u68c0\u90a3\u8fb9\u6309\u540c\u6837\u7684\u6587\u5b57\u8ba4\u63a7\u4ef6(\u8bfb\u5c4f\u65f6\u6709\u5b57\u7684\u63a7\u4ef6\u4e0d\u5e26\u8d44\u6e90 id)\u3002
 */
class SelfCheckTargetActivity : Activity() {
    private val main = Handler(Looper.getMainLooper())
    private var taps = 0
    private var ticks = 0
    private lateinit var count: TextView
    private lateinit var tick: TextView
    private lateinit var strip: View

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLanguage.wrap(newBase))
    }

    private val ticker = object : Runnable {
        override fun run() {
            ticks++
            tick.text = tr(R.string.selfcheck_target_tick, ticks)
            strip.setBackgroundColor(if (ticks % 2 == 0) STRIP_DARK else STRIP_LIGHT)
            main.postDelayed(this, TICK_MS)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val shown = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) display else @Suppress("DEPRECATION") windowManager.defaultDisplay
        if ((shown?.displayId ?: Display.DEFAULT_DISPLAY) == Display.DEFAULT_DISPLAY) {
            finish()
            return
        }
        current = WeakReference(this)
        setContentView(content())
    }

    // \u518d\u6253\u5f00\u4e00\u6b21\u65f6\u4ece\u5934\u6765:\u8ba1\u6570\u6e05\u96f6\u3001\u8f93\u5165\u6846\u6e05\u7a7a\u3001\u6eda\u56de\u9876\u4e0a
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setContentView(content())
    }

    // \u770b\u5f97\u89c1\u5c31\u4e00\u76f4\u8df3(\u865a\u62df\u5c4f\u4e0a\u7684\u9875\u9762\u4e0d\u4e00\u5b9a\u62ff\u5230\u7126\u70b9,\u4e0d\u6309 onResume \u7b97)
    override fun onStart() {
        super.onStart()
        main.removeCallbacks(ticker)
        if (::tick.isInitialized) main.post(ticker)
    }

    override fun onStop() {
        super.onStop()
        main.removeCallbacks(ticker)
    }

    override fun onDestroy() {
        main.removeCallbacks(ticker)
        if (current?.get() === this) current = null
        super.onDestroy()
    }

    private fun content(): View {
        taps = 0
        val pad = (16 * resources.displayMetrics.density).toInt()
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
            setBackgroundColor(Color.WHITE)
        }
        fun text(id: Int, s: String, size: Float) = TextView(this).apply {
            this.id = id
            text = s
            textSize = size
            setTextColor(Color.BLACK)
            setPadding(0, pad / 4, 0, pad / 4)
        }
        column.addView(text(R.id.selfcheck_title, tr(R.string.selfcheck_target_title), 20f))
        column.addView(text(R.id.selfcheck_note, tr(R.string.selfcheck_target_note), 14f))
        count = text(R.id.selfcheck_count, tr(R.string.selfcheck_target_taps, 0), 16f)
        column.addView(count)
        column.addView(Button(this).apply {
            id = R.id.selfcheck_button
            text = tr(R.string.selfcheck_target_button)
            // \u6309\u94ae\u9ed8\u8ba4\u6309\u4e3b\u9898\u663e\u793a\u6210\u5168\u5927\u5199,\u8bfb\u5c4f\u8bfb\u5230\u7684\u4e5f\u5c31\u53d8\u4e86\u6837:\u7167\u5199\u7684\u6837\u5b50\u663e\u793a
            isAllCaps = false
            setOnClickListener {
                taps++
                count.text = tr(R.string.selfcheck_target_taps, taps)
            }
        })
        column.addView(EditText(this).apply {
            id = R.id.selfcheck_input
            hint = tr(R.string.selfcheck_target_input)
            inputType = InputType.TYPE_CLASS_TEXT
            isSingleLine = true
        }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        tick = text(R.id.selfcheck_tick, tr(R.string.selfcheck_target_tick, ticks), 14f)
        column.addView(tick)
        strip = View(this).apply { setBackgroundColor(STRIP_DARK) }
        column.addView(strip, LinearLayout.LayoutParams(MATCH_PARENT, pad * 4))
        val rows = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        for (i in 1..ROWS) rows.addView(text(View.NO_ID, tr(R.string.selfcheck_target_row, i), 16f).apply { setPadding(0, pad, 0, pad) })
        column.addView(ScrollView(this).apply {
            id = R.id.selfcheck_list
            addView(rows)
        }, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        return column
    }

    companion object {
        private const val TICK_MS = 250L
        private const val ROWS = 60
        private val STRIP_DARK = Color.rgb(0x33, 0x33, 0x33)
        private val STRIP_LIGHT = Color.rgb(0xEE, 0xEE, 0xEE)

        @Volatile private var current: WeakReference<SelfCheckTargetActivity>? = null

        /** \u6253\u5f00\u8fd9\u4e00\u9875\u7528\u7684 intent:\u6307\u660e\u7ec4\u4ef6,\u5355\u72ec\u4e00\u4e2a\u4efb\u52a1,\u4e0d\u8fdb\u6700\u8fd1\u4efb\u52a1\u3002 */
        fun intent(context: Context): Intent = Intent()
            .setClassName(context.packageName, SystemIntents.OWN_PAGE_CLASS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        /** \u81ea\u68c0\u7ed3\u675f\u6216\u53d6\u6d88:\u8fd8\u5f00\u7740\u5c31\u5173\u6389\u3002\u4e3b\u7ebf\u7a0b\u8c03\u3002 */
        fun finishOpen() {
            current?.get()?.finish()
            current = null
        }
    }
}
