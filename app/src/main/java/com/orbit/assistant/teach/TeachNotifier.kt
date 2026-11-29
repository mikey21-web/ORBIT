package com.orbit.assistant.teach

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import com.orbit.assistant.R
import com.orbit.assistant.i18n.tr
import com.orbit.assistant.core.learn.teach.TeachPhase

/** \u91c7\u96c6\u6216\u6682\u505c\u65f6\u7684\u5e38\u9a7b\u901a\u77e5\u3002\u6ca1\u6709\u8fd9\u6761\u901a\u77e5\u5c31\u4e0d\u7b97\u5728\u770b\uff1b\u8fdb\u7a0b\u6ca1\u4e86\u4e0d\u4f1a\u81ea\u5df1\u518d\u91c7\u3002 */
object TeachNotifier {
    const val PAUSE = "com.orbit.assistant.teach.PAUSE"
    const val RESUME = "com.orbit.assistant.teach.RESUME"
    const val END = "com.orbit.assistant.teach.END"
    const val DISCARD = "com.orbit.assistant.teach.DISCARD"
    private const val CHANNEL = "teach"
    private const val ID = 7

    /** \u901a\u77e5\u53ea\u662f\u9644\u52a0\u63d0\u793a\u3002\u5931\u8d25\uff08\u4f8b\u5982\u6ca1\u6709\u901a\u77e5\u6743\u9650\uff09\u4e0d\u5f71\u54cd\u91c7\u96c6\uff1b\u91c7\u96c6\u9760 [TeachChip]\u3002 */
    fun tryShow(context: Context, phase: TeachPhase) {
        runCatching { show(context, phase) }
    }

    fun show(context: Context, phase: TeachPhase) {
        if (phase != TeachPhase.Recording && phase != TeachPhase.Paused) {
            cancel(context)
            return
        }
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, tr(R.string.teach_channel), NotificationManager.IMPORTANCE_LOW))
        val learning = phase == TeachPhase.Recording
        val builder = Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(tr(if (learning) R.string.teach_learning else R.string.teach_paused))
            .setContentText(tr(R.string.teach_notification))
            .setOngoing(learning)
            .setContentIntent(open(context))
        if (learning) builder.addAction(action(context, PAUSE, tr(R.string.teach_pause), 1))
        else builder.addAction(action(context, RESUME, tr(R.string.teach_resume), 2))
        builder.addAction(action(context, END, tr(R.string.teach_end), 3))
        builder.addAction(action(context, DISCARD, tr(R.string.teach_discard), 4))
        nm.notify(ID, builder.build())
    }

    fun cancel(context: Context) {
        context.getSystemService(NotificationManager::class.java).cancel(ID)
    }

    private fun action(context: Context, name: String, title: String, request: Int): Notification.Action {
        val intent = Intent(context, TeachReceiver::class.java).setAction(name)
        val pending = PendingIntent.getBroadcast(
            context, request, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val icon = Icon.createWithResource(context, R.drawable.ic_notification)
        return Notification.Action.Builder(icon, title, pending).build()
    }

    private fun open(context: Context): PendingIntent = PendingIntent.getActivity(
        context, 5,
        com.orbit.assistant.task.TaskService.openAppIntent(context).putExtra(com.orbit.assistant.ui.MainActivity.EXTRA_OPEN_TEACH, true),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
}
