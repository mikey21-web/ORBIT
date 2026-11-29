package com.orbit.assistant.shell

import androidx.annotation.Keep
import com.orbit.assistant.cap.phone.shell.ScreenInspect

/**
 * \u53ea\u8bfb\u8bfb\u5c4f\u7684\u5165\u53e3:\u7535\u8111\u7aef CLI(`orbit screen`)\u7684\u547d\u4ee4\u91cc\u5199\u7684\u662f\u8fd9\u4e2a\u5168\u540d,\u4e0d\u968f\u5185\u90e8\u91cd\u6784\u6539\u540d;\u5b9e\u73b0\u5728\u624b\u673a\u80fd\u529b\u91cc\u3002
 * `CLASSPATH=<base.apk> app_process /system/bin com.orbit.assistant.shell.ScreenInspectMain`
 */
@Keep
object ScreenInspectMain {
    @JvmStatic
    fun main(args: Array<String>) = ScreenInspect.main(args)
}
