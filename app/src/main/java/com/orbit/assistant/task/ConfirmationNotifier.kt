package com.orbit.assistant.task

import com.orbit.assistant.core.cap.root.ROOT_CONFIRM_APP
import com.orbit.assistant.i18n.tr
import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import com.orbit.assistant.R
import com.orbit.assistant.task.alertQuietly
import com.orbit.assistant.core.agent.TaskState
import com.orbit.assistant.core.safety.gate.ConfirmationRequest
import com.orbit.assistant.core.safety.gate.IrrevAction

/**
 * \u786e\u8ba4\u5361\u7247\u548c\u901a\u77e5\u4e0a\u7684\u6587\u5b57\u3002\u5b57\u6bb5\u90fd\u662f\u6a21\u578b\u5199\u7684:\u53ea\u5f53\u7eaf\u6587\u672c\u7528(\u4e0d\u89e3\u6790\u4efb\u4f55\u6807\u8bb0);
 * \u6362\u884c\u3001\u884c\u5206\u9694\u7b26\u538b\u6210\u7a7a\u683c,\u53bb\u6389\u63a7\u5236\u5b57\u7b26\u3001\u96f6\u5bbd\u5b57\u7b26\u548c\u6587\u5b57\u65b9\u5411\u63a7\u5236\u7b26;
 * \u5b57\u6bb5\u91cc\u7684\u300c·\u300d\u548c\u5192\u53f7\u6362\u6210\u522b\u7684\u7b26\u53f7,\u62fc\u4e0d\u51fa\u5047\u7684\u300c· \u91d1\u989d:\u300d\u4e00\u7c7b\u5b57\u6bb5\u3002
 */
object ConfirmationCopy {
    /** \u6536\u8d77\u65f6\u90a3\u4e00\u884c\u91cc\u5185\u5bb9\u663e\u793a\u7684\u5b57\u6570\u3002 */
    const val CONTENT_MAX = 60
    /** \u5c55\u5f00\u7684\u5361\u7247\u548c\u901a\u77e5\u91cc\u5185\u5bb9\u6700\u591a\u663e\u793a\u7684\u5b57\u6570(\u548c\u7533\u62a5\u65f6\u7684\u4e0a\u9650\u4e00\u81f4)\u3002 */
    const val DETAIL_MAX = 200
    /** \u786e\u8ba4\u5361\u7247\u4e0a\u7684\u8bf4\u660e:\u53ea\u6709\u82b1\u94b1\u7684\u64cd\u4f5c\u8981\u4f60\u540c\u610f,\u6bcf\u6b21\u53ea\u540c\u610f\u8fd9\u4e00\u6b21\u3002 */
    val NOTE: String get() = tr(R.string.confirm_note)

    fun actionLabel(action: IrrevAction): String = when (action) {
        IrrevAction.send -> tr(R.string.chat_send)
        IrrevAction.pay -> tr(R.string.confirm_pay)
        IrrevAction.delete -> tr(R.string.confirm_delete)
        IrrevAction.order -> tr(R.string.confirm_order)
        IrrevAction.submit -> tr(R.string.confirm_submit)
        IrrevAction.other -> tr(R.string.confirm_other)
    }

    /** root \u547d\u4ee4\u4e0d\u5728\u54ea\u4e2a App \u91cc:\u5361\u7247\u6807\u9898\u8bf4\u662f root \u547d\u4ee4,\u300c\u5728\u54ea\u91cc\u300d\u8bf4\u6574\u90e8\u624b\u673a,\u547d\u4ee4\u6574\u6761\u663e\u793a(\u4f1a\u6539\u52a8\u4e1c\u897f\u7684\u624d\u95ee)\u3002 */
    private fun root(r: ConfirmationRequest) = r.app == ROOT_CONFIRM_APP

    fun title(r: ConfirmationRequest) = tr(R.string.confirm_title, if (root(r)) tr(R.string.confirm_root) else actionLabel(r.action))

    /** \u6536\u8d77\u7684\u4e00\u884c:\u300c\u5728 <App \u540d> · \u5bf9\u8c61:<\u5bf9\u8c01> · \u5185\u5bb9:<\u524d 60 \u5b57> · \u91d1\u989d:<\u591a\u5c11>\u300d;\u7a7a\u7684\u5b57\u6bb5\u4e0d\u5199\u3002 */
    fun body(r: ConfirmationRequest, appName: String): String = fields(r, appName, CONTENT_MAX).joinToString(" · ")

    /** \u5c55\u5f00\u7684\u5361\u7247\u548c\u901a\u77e5\u5927\u5b57:\u4e00\u884c\u4e00\u4e2a\u5b57\u6bb5,\u5185\u5bb9\u663e\u793a\u5b8c\u6574(\u6700\u591a 200 \u5b57)\u3002 */
    fun detail(r: ConfirmationRequest, appName: String): String = fields(r, appName, if (root(r)) Int.MAX_VALUE else DETAIL_MAX).joinToString("\n")

    private fun fields(r: ConfirmationRequest, appName: String, contentMax: Int): List<String> {
        val content = plain(r.content).let { if (it.length > contentMax) it.take(contentMax) + "…" else it }
        return listOfNotNull(
            tr(R.string.confirm_in_app, if (root(r)) tr(R.string.confirm_root_where) else plain(appName)),
            plain(r.target).takeIf { it.isNotEmpty() }?.let { tr(R.string.confirm_target, it) },
            content.takeIf { it.isNotEmpty() }?.let { tr(R.string.confirm_content, it) },
            r.amount?.let(::plain)?.takeIf { it.isNotEmpty() }?.let { tr(R.string.payment_amount, it) },
        )
    }

    private val INVISIBLE = Regex("[\\u061C\\u200B-\\u200F\\u202A-\\u202E\\u2060-\\u2069\\uFEFF]")
    private val SPACES = Regex("[\\s\\u2028\\u2029\\u0085\\u00A0\\u3000]+")

    private fun plain(s: String) = s.replace(INVISIBLE, "").replace(SPACES, " ")
        .filterNot { Character.isISOControl(it) }
        .replace('·', '/').replace(':', '∶').replace('\uff1a', '∶')
        .trim()
}

/** \u786e\u8ba4\u5173\u5361\u7684\u9192\u76ee\u901a\u77e5:\u548c\u63a5\u7ba1\u540c\u4e00\u4e2a\u9ad8\u4f18\u5148\u7ea7\u9891\u9053,\u6309\u94ae\u300c\u540c\u610f\u300d\u300c\u4e0d\u540c\u610f\u300d\u3002 */
object ConfirmationNotifier {
    /** \u901a\u77e5\u6309\u94ae\u548c\u5361\u7247\u6309\u94ae\u5e26\u4e0a\u5b83,\u670d\u52a1\u636e\u6b64\u4e22\u6389\u70b9\u5728\u65e7\u901a\u77e5\u3001\u65e7\u5361\u7247\u4e0a\u7684\u56de\u7b54\u3002 */
    const val EXTRA_REQUEST = "confirmation_request"

    /** App \u7684\u663e\u793a\u540d;\u8bfb\u4e0d\u5230(\u6ca1\u88c5\u3001\u5305\u4e0d\u53ef\u89c1)\u65f6\u7528\u5305\u540d\u3002 */
    fun appLabel(context: Context, packageName: String): String = if (packageName == ROOT_CONFIRM_APP) tr(R.string.confirm_root_where) else try {
        val pm = context.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0)).toString().ifBlank { packageName }
    } catch (_: PackageManager.NameNotFoundException) {
        packageName
    }

    /** \u6bcf\u6b21\u7533\u62a5\u4e00\u4e2a\u7f16\u53f7:\u5faa\u73af\u6bcf\u6b21\u7533\u62a5\u90fd\u65b0\u5efa\u4e00\u4e2a\u7b49\u5f85\u72b6\u6001,\u540c\u4e00\u8fdb\u7a0b\u91cc\u7684\u670d\u52a1\u548c\u754c\u9762\u62ff\u5230\u7684\u662f\u540c\u4e00\u4e2a\u5bf9\u8c61\u3002 */
    fun requestKey(state: TaskState.WaitingConfirmation): Int = System.identityHashCode(state)

    /** \u6309\u94ae Intent \u7684 data:\u6bcf\u6b21\u7533\u62a5\u3001\u6bcf\u4e2a\u6309\u94ae\u5404\u4e0d\u76f8\u540c,\u7cfb\u7edf\u4e0d\u4f1a\u628a\u65e7\u901a\u77e5\u4e0a\u7684\u6309\u94ae\u6362\u6210\u65b0\u7533\u62a5\u7684\u3002 */
    fun intentData(key: Int, approve: Boolean) = "orbit-confirm://request/$key/" + if (approve) "approve" else "decline"

    fun build(
        context: Context, channel: String, state: TaskState.WaitingConfirmation, service: Class<*>, approveAction: String, declineAction: String,
        contentIntent: PendingIntent,
        /** \u51e0\u4e2a\u4efb\u52a1\u540c\u65f6\u7b49\u786e\u8ba4\u65f6\u5404\u7528\u4e00\u6bb5\u8bf7\u6c42\u7801,\u6309\u94ae\u518d\u5e26\u4e0a [runExtra] \u6807\u660e\u662f\u54ea\u4e2a\u4efb\u52a1\u7684\u3002 */
        codeOffset: Int = 0,
        runExtra: Pair<String, String>? = null,
        /** \u7167\u53d1\u4f46\u4e0d\u54cd\u3001\u4e0d\u5f39\u6a2a\u5e45(\u60ac\u6d6e\u80f6\u56ca\u6b63\u5728\u663e\u793a\u65f6),\u89c1 [alertQuietly]\u3002 */
        quiet: Boolean = false,
    ): Notification {
        val r = state.request
        val key = requestKey(state)
        val app = appLabel(context, r.app)
        fun button(title: Int, action: String, approve: Boolean, code: Int): Notification.Action {
            val pi = PendingIntent.getService(
                context, code + codeOffset,
                Intent(context, service).setAction(action).setData(Uri.parse(intentData(key, approve))).putExtra(EXTRA_REQUEST, key)
                    .apply { runExtra?.let { (k, v) -> putExtra(k, v) } },
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_CANCEL_CURRENT,
            )
            return Notification.Action.Builder(null, context.getString(title), pi).apply {
                // \u9501\u5c4f\u4e0a\u70b9\u300c\u540c\u610f\u300d\u8981\u5148\u89e3\u9501
                if (approve && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) setAuthenticationRequired(true)
            }.build()
        }
        // \u9501\u5c4f\u4e0a\u53ea\u9732\u51fa\u8981\u540c\u610f\u54ea\u4e00\u7c7b\u64cd\u4f5c,\u5bf9\u8c61\u548c\u5185\u5bb9\u89e3\u9501\u540e\u624d\u770b\u5f97\u5230
        val public = Notification.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(ConfirmationCopy.title(r))
            .setContentText(context.getString(R.string.confirmation_locked_hint))
            .build()
        return Notification.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(ConfirmationCopy.title(r))
            .setContentText(ConfirmationCopy.body(r, app))
            .setStyle(Notification.BigTextStyle().bigText(ConfirmationCopy.detail(r, app)))
            .setCategory(Notification.CATEGORY_REMINDER)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setPublicVersion(public)
            .setOnlyAlertOnce(true)
            .setContentIntent(contentIntent)
            .addAction(button(R.string.action_approve, approveAction, true, 20))
            .addAction(button(R.string.action_decline, declineAction, false, 21))
            .apply { if (quiet) alertQuietly() }
            .build()
    }
}
