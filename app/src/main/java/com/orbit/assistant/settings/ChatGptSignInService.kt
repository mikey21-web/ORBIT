package com.orbit.assistant.settings

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import com.orbit.assistant.OrbitApp
import com.orbit.assistant.R
import com.orbit.assistant.i18n.tr
import com.orbit.assistant.task.TaskService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * \u7528 ChatGPT \u767b\u5f55\u671f\u95f4\u7684\u524d\u53f0\u670d\u52a1:Orbit \u9000\u5230\u540e\u53f0\u3001\u7528\u6237\u5728\u6d4f\u89c8\u5668\u91cc\u767b\u5f55\u65f6\u6491\u4f4f\u8fdb\u7a0b,\u7cfb\u7edf\u4e0d\u51bb\u7ed3\u5b83,
 * \u672c\u673a\u56de\u8c03\u624d\u6709\u4eba\u63a5\u3001\u6362\u4ee4\u724c\u4e0d\u88ab\u803d\u8bef\u3002\u53ea\u6302\u4e00\u6761\u5b89\u9759\u7684\u901a\u77e5,\u4e0a\u9762\u80fd\u300c\u53d6\u6d88\u300d\u8fd9\u6b21\u767b\u5f55\u3002
 * \u4e0d\u81ea\u5df1\u505a\u4e8b:\u767b\u5f55\u8dd1\u5728 [ChatGptSignIns] \u91cc,\u8fd9\u91cc\u770b\u7740\u5b83\u7684 running,\u767b\u5f55\u4e00\u7ed3\u675f(\u6210\u529f\u3001\u5931\u8d25\u3001\u53d6\u6d88\u3001\u8d85\u65f6)\u5c31\u505c\u3002
 */
class ChatGptSignInService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val signIns get() = (application as OrbitApp).chatGptSignIn
    private var watch: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        TaskService.ensureChannels(this)
        // startForegroundService \u4e4b\u540e\u5fc5\u987b\u5c3d\u5feb\u8fdb\u524d\u53f0,\u54ea\u6015\u9a6c\u4e0a\u5c31\u8981\u505c;\u8fdb\u4e0d\u4e86\u524d\u53f0\u5c31\u6b64\u505c\u4e0b,\u767b\u5f55\u7167\u5e38(\u53ea\u662f\u5c11\u4e86\u8fd9\u5c42\u4fdd\u62a4)
        val foreground = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(NOTIFICATION_ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else {
                startForeground(NOTIFICATION_ID, notification())
            }
        }.onFailure { Log.w(TAG, "sign-in service could not enter the foreground", it) }.isSuccess
        if (intent?.action == ACTION_CANCEL) signIns.cancel()
        if (FeatureFlags.get(this).quitRequested()) signIns.cancel()
        if (!foreground || FeatureFlags.get(this).quitRequested()) {
            stopSelf()
            return START_NOT_STICKY
        }
        watch?.cancel()
        watch = scope.launch {
            signIns.running.first { !it }
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
        // \u8fdb\u7a0b\u6ca1\u4e86\u767b\u5f55\u4e5f\u5c31\u6ca1\u4e86,\u4e0d\u7528\u91cd\u5efa
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun notification(): Notification {
        val cancel = PendingIntent.getService(this, 1, Intent(this, ChatGptSignInService::class.java).setAction(ACTION_CANCEL),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return Notification.Builder(this, TaskService.CHANNEL_PROGRESS)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(signIns.noticeTitle ?: tr(R.string.chatgpt_signin_notif_title))
            .setContentText(signIns.noticeBody ?: tr(R.string.chatgpt_signin_notif_body))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(TaskService.openApp(this))
            .addAction(Notification.Action.Builder(null, tr(R.string.cancel), cancel).build())
            .build()
    }

    companion object {
        private const val TAG = "OrbitChatGpt"
        private const val ACTION_CANCEL = "com.orbit.assistant.chatgpt.CANCEL_SIGN_IN"
        /** \u548c\u4efb\u52a1\u3001\u7535\u8111\u8fde\u63a5\u7684\u901a\u77e5\u9519\u5f00\u3002 */
        private const val NOTIFICATION_ID = 30_002

        /** \u767b\u5f55\u5f00\u59cb\u65f6\u8c03(\u7528\u6237\u521a\u70b9\u4e86\u767b\u5f55,Orbit \u5728\u524d\u53f0,\u53ef\u4ee5\u5f00\u524d\u53f0\u670d\u52a1);\u5f00\u4e0d\u4e86\u629b\u51fa,\u7531\u8c03\u7528\u65b9\u8bb0\u4e0b\u3002 */
        fun start(context: Context) {
            if (FeatureFlags.get(context).quitRequested()) return
            context.startForegroundService(Intent(context, ChatGptSignInService::class.java))
        }
    }
}
