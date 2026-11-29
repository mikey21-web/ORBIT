package com.orbit.assistant.cap.sandbox

import com.orbit.assistant.i18n.tr
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import com.orbit.assistant.R
import com.orbit.assistant.core.cap.sandbox.SandboxStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import com.orbit.assistant.sandbox.SandboxService
import com.orbit.assistant.settings.FeatureFlags

/**
 * \u8fd0\u884c\u73af\u5883\u51c6\u5907\u671f\u95f4\u7684\u524d\u53f0\u670d\u52a1(\u7c7b\u578b dataSync,\u5b89\u5353\u8981\u6c42\u957f\u65f6\u95f4\u540e\u53f0\u5de5\u4f5c\u6709\u524d\u53f0\u670d\u52a1)\u3002
 * \u53ea\u663e\u793a\u4e00\u6761\u4f4e\u4f18\u5148\u7ea7\u7684\u300cOrbit \u6b63\u5728\u51c6\u5907\u300d,\u51c6\u5907\u5b8c\u5c31\u64a4\u6389;\u4e0d\u53d1\u7ed3\u679c\u901a\u77e5\u3002\u51c6\u5907\u672c\u8eab\u5728 [RuntimePreparer] \u91cc\u3002
 */
open class SandboxForeground : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var watcher: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(CHANNEL, tr(R.string.notif_channel_prepare), NotificationManager.IMPORTANCE_MIN))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // startForegroundService \u4e4b\u540e\u5fc5\u987b\u5c3d\u5feb\u8fdb\u5165\u524d\u53f0
        startForeground(ID, notification(null), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        if (FeatureFlags.get(this).quitRequested()) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        if (watcher?.isActive == true) return START_NOT_STICKY
        watcher = scope.launch {
            val nm = getSystemService(NotificationManager::class.java)
            val progress = launch {
                SandboxState.get(this@SandboxForeground).status.collect { s ->
                    if (s is SandboxStatus.Installing) nm.notify(ID, notification(s.percent))
                }
            }
            RuntimePreparer.current?.join()
            progress.cancel()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun notification(percent: Int?): Notification = Notification.Builder(this, CHANNEL)
        .setSmallIcon(R.drawable.ic_notification)
        .setContentTitle(tr(R.string.notif_preparing))
        .apply { if (percent != null) setProgress(100, percent, false) }
        .setOngoing(true)
        .setOnlyAlertOnce(true)
        .build()

    companion object {
        private const val CHANNEL = "runtime_prepare"
        private const val ID = 20

        /** \u8fdb\u5165\u524d\u53f0\u3001\u7b49 [RuntimePreparer] \u5f53\u524d\u7684\u51c6\u5907\u7ed3\u675f\u3002\u53ea\u7531 [RuntimePreparer] \u8c03\u7528\u3002 */
        internal fun start(context: Context) {
            context.startForegroundService(Intent(context, SandboxService::class.java))
        }
    }
}
