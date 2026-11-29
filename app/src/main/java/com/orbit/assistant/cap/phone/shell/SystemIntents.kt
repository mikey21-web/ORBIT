package com.orbit.assistant.cap.phone.shell

import android.content.Intent
import android.net.Uri
import android.provider.AlarmClock
import android.provider.CalendarContract
import com.orbit.assistant.core.screen.uistate.SystemAction

/**
 * \u7cfb\u7edf\u52a8\u4f5c\u7528\u7684\u5b89\u5353\u6807\u51c6 intent:\u8bbe\u95f9\u949f\u3001\u8ba1\u65f6\u5668\u3001\u6253\u5f00\u95f9\u949f\u5217\u8868(AlarmClock),\u6253\u5f00\u9884\u586b\u597d\u7684\u65b0\u65e5\u7a0b(CalendarContract \u7684\u63d2\u5165\u9875)\u3002
 * \u5148\u5199\u6210\u4e0e\u5b89\u5353\u65e0\u5173\u7684 [Spec](\u5355\u6d4b\u76f4\u63a5\u6bd4),\u518d\u6362\u6210 [Intent]\u3002\u5185\u7f6e\u52a9\u624b\u53ea\u653e\u884c\u8fd9\u51e0\u79cd([allowed]),\u4e0d\u66ff Orbit \u542f\u52a8\u4efb\u610f\u7684 intent\u3002
 */
object SystemIntents {
    /** \u65e5\u7a0b\u63d2\u5165\u9875\u6309\u7c7b\u578b\u5339\u914d:\u76f4\u63a5\u5199\u660e\u7c7b\u578b,\u4e0d\u9760\u65e5\u5386\u63d0\u4f9b\u65b9\u53bb\u67e5(\u67e5\u5b83\u8981\u65e5\u5386\u7684\u53ef\u89c1\u6027)\u3002 */
    const val EVENTS_TYPE = "vnd.android.cursor.dir/event"
    const val EVENTS_URI = "content://${CalendarContract.AUTHORITY}/events"

    /** Orbit \u7684\u517c\u5bb9\u6027\u81ea\u68c0\u9875:\u5185\u7f6e\u52a9\u624b\u8ba4\u51fa\u8fd9\u4e2a\u7ec4\u4ef6\u540e\u4ee5 shell \u8eab\u4efd\u76f4\u63a5\u5f00\u5230 Orbit \u7684\u5c4f\u4e0a,\u4e0d\u6309 [allowed] \u8d70\u3002 */
    const val OWN_PAGE_CLASS = "com.orbit.assistant.selfcheck.SelfCheckTargetActivity"

    /** \u80fd\u63a5\u8fd9\u4e2a intent \u7684\u4e00\u4e2a\u9875\u9762;[system] \u662f\u7cfb\u7edf\u81ea\u5e26\u7684 App\u3002 */
    data class Handler(val packageName: String, val className: String, val system: Boolean)

    /**
     * \u4ea4\u7ed9\u54ea\u4e00\u4e2a:\u53ea\u6709\u4e00\u4e2a\u5c31\u662f\u5b83;\u7528\u6237\u8bbe\u8fc7\u9ed8\u8ba4\u7684([defaultPackage],\u7cfb\u7edf\u6309\u9ed8\u8ba4\u89e3\u6790\u51fa\u6765\u7684\u5305,\u4e0d\u662f\u9009\u62e9\u5668)\u7528\u9ed8\u8ba4\u7684;
     * \u5426\u5219\u5148\u6311\u7cfb\u7edf\u81ea\u5e26\u7684,\u518d\u6309\u5148\u540e\u3002\u76f4\u63a5\u6307\u5b9a\u5230\u90a3\u4e2a\u9875\u9762:\u6084\u6084\u8bbe\u597d\u7684\u52a8\u4f5c\u4e0d\u8be5\u5728 Orbit \u7684\u5c4f\u4e0a\u7559\u4e00\u4e2a\u300c\u7528\u54ea\u4e00\u4e2a\u300d\u7684\u9009\u62e9\u6846\u3002
     * \u6ca1\u6709\u4e3a null(\u4e0d\u652f\u6301,\u6a21\u578b\u9000\u56de\u53bb\u64cd\u4f5c\u754c\u9762)\u3002
     */
    fun choose(handlers: List<Handler>, defaultPackage: String?): Handler? =
        handlers.singleOrNull()
            ?: handlers.firstOrNull { it.packageName == defaultPackage }
            ?: handlers.firstOrNull { it.system }
            ?: handlers.firstOrNull()

    /** \u4e00\u4e2a intent \u7684\u5185\u5bb9:\u52a8\u4f5c\u3001\u6570\u636e\u548c\u7c7b\u578b\u3001\u9644\u52a0\u503c(\u53ea\u6709 Int\u3001Long\u3001Boolean\u3001String\u3001\u6574\u6570\u5217\u8868)\u3002 */
    data class Spec(val action: String, val data: String? = null, val type: String? = null, val extras: Map<String, Any> = emptyMap())

    fun spec(a: SystemAction): Spec = when (a) {
        is SystemAction.SetAlarm -> Spec(AlarmClock.ACTION_SET_ALARM, extras = buildMap {
            put(AlarmClock.EXTRA_HOUR, a.hour)
            put(AlarmClock.EXTRA_MINUTES, a.minute)
            // \u4e0d\u5f00\u65f6\u949f\u7684\u754c\u9762:\u76f4\u63a5\u8bbe\u597d
            put(AlarmClock.EXTRA_SKIP_UI, true)
            a.label?.let { put(AlarmClock.EXTRA_MESSAGE, it) }
            if (a.days.isNotEmpty()) put(AlarmClock.EXTRA_DAYS, ArrayList(a.days))
            a.vibrate?.let { put(AlarmClock.EXTRA_VIBRATE, it) }
        })
        is SystemAction.SetTimer -> Spec(AlarmClock.ACTION_SET_TIMER, extras = buildMap {
            put(AlarmClock.EXTRA_LENGTH, a.seconds)
            put(AlarmClock.EXTRA_SKIP_UI, true)
            a.label?.let { put(AlarmClock.EXTRA_MESSAGE, it) }
        })
        SystemAction.ShowAlarms -> Spec(AlarmClock.ACTION_SHOW_ALARMS)
        is SystemAction.AddCalendarEvent -> Spec(Intent.ACTION_INSERT, EVENTS_URI, EVENTS_TYPE, buildMap {
            put(CalendarContract.Events.TITLE, a.title)
            put(CalendarContract.EXTRA_EVENT_BEGIN_TIME, a.beginMs)
            a.endMs?.let { put(CalendarContract.EXTRA_EVENT_END_TIME, it) }
            if (a.allDay) put(CalendarContract.EXTRA_EVENT_ALL_DAY, true)
            a.location?.let { put(CalendarContract.Events.EVENT_LOCATION, it) }
            a.description?.let { put(CalendarContract.Events.DESCRIPTION, it) }
        })
    }

    /** \u5185\u7f6e\u52a9\u624b\u53ea\u66ff Orbit \u542f\u52a8\u8fd9\u51e0\u79cd:\u52a8\u4f5c\u5728\u8868\u91cc,\u63d2\u5165\u7684\u53ea\u80fd\u662f\u65e5\u7a0b\u3002 */
    fun allowed(action: String?, data: String?): Boolean = when (action) {
        AlarmClock.ACTION_SET_ALARM, AlarmClock.ACTION_SET_TIMER, AlarmClock.ACTION_SHOW_ALARMS -> data == null
        Intent.ACTION_INSERT -> data == EVENTS_URI
        else -> false
    }

    fun toIntent(s: Spec): Intent {
        val i = Intent(s.action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        when {
            s.data != null && s.type != null -> i.setDataAndType(Uri.parse(s.data), s.type)
            s.data != null -> i.data = Uri.parse(s.data)
            s.type != null -> i.type = s.type
        }
        for ((k, v) in s.extras) when (v) {
            is Int -> i.putExtra(k, v)
            is Long -> i.putExtra(k, v)
            is Boolean -> i.putExtra(k, v)
            is String -> i.putExtra(k, v)
            is ArrayList<*> -> i.putIntegerArrayListExtra(k, ArrayList(v.filterIsInstance<Int>()))
            else -> error("unsupported extra $k")
        }
        return i
    }
}
