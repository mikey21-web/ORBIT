package com.orbit.assistant.i18n

import android.content.res.Resources
import com.orbit.assistant.R
import java.util.Locale
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes

/**
 * \u754c\u9762\u6587\u5b57\u4ece\u54ea\u91cc\u53d6\u3002App \u91cc\u662f\u6309 App \u8bed\u8a00\u53d6\u7684\u5b89\u5353\u8d44\u6e90([ResourceTexts]);JVM \u5355\u6d4b\u91cc\u6362\u6210\u76f4\u63a5\u8bfb\u8d44\u6e90\u6587\u4ef6\u7684\u5b9e\u73b0\u3002
 * Compose \u91cc\u80fd\u7528 stringResource \u7684\u5730\u65b9\u7167\u5e38\u7528;\u8fd9\u91cc\u7ed9\u754c\u9762\u4ee5\u5916\u7b97\u6587\u5b57\u7684\u4ee3\u7801(\u72b6\u6001\u6587\u6848\u3001\u901a\u77e5\u3001\u670d\u52a1\u3001\u60ac\u6d6e\u80f6\u56ca\u7684\u6570\u636e)\u7528\u3002
 */
interface UiTexts {
    fun string(@StringRes id: Int, args: Array<out Any?>): String
    fun plural(@PluralsRes id: Int, count: Int, args: Array<out Any?>): String
}

/** \u8fdb\u7a0b\u91cc\u6b64\u523b\u7528\u7684 [UiTexts]:App \u542f\u52a8\u65f6\u88c5\u4e0a\u3002 */
object UiText {
    @Volatile
    var source: UiTexts? = null

    internal fun require(): UiTexts = source ?: error("UiText.source is not installed")
}

/** \u53d6\u4e00\u6761\u754c\u9762\u6587\u5b57;\u6709 [args] \u65f6\u6309\u683c\u5f0f\u586b\u8fdb\u53bb(\u548c Resources.getString \u4e00\u6837)\u3002 */
fun tr(@StringRes id: Int, vararg args: Any?): String = UiText.require().string(id, args)

/** \u53d6\u4e00\u6761\u968f\u6570\u91cf\u53d8\u5316\u7684\u754c\u9762\u6587\u5b57;\u4e0d\u7ed9 [args] \u65f6\u628a [count] \u5f53\u552f\u4e00\u7684\u53c2\u6570\u586b\u8fdb\u53bb\u3002 */
fun trPlural(@PluralsRes id: Int, count: Int, vararg args: Any?): String = UiText.require().plural(id, count, args)

/** \u5b89\u5353\u8d44\u6e90\u5b9e\u73b0;[resources] \u6bcf\u6b21\u53d6,\u6362\u4e86\u8bed\u8a00\u5c31\u8ddf\u7740\u6362\u3002 */
class ResourceTexts(private val resources: () -> Resources) : UiTexts {
    override fun string(id: Int, args: Array<out Any?>): String =
        if (args.isEmpty()) resources().getString(id) else resources().getString(id, *args)

    override fun plural(id: Int, count: Int, args: Array<out Any?>): String =
        resources().getQuantityString(id, count, *(if (args.isEmpty()) arrayOf(count) else args))
}

/** \u754c\u9762\u8bed\u8a00\u5bf9\u5e94\u7684 Locale:\u661f\u671f\u3001\u6708\u4efd\u7684\u540d\u5b57\u6309\u5b83\u5199\u3002 */
fun uiLocale(): Locale = Locale.forLanguageTag(tr(R.string.ui_locale))
