package com.orbit.assistant.mcp

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import com.orbit.assistant.OrbitApp
import com.orbit.assistant.R
import com.orbit.assistant.i18n.tr
import com.orbit.assistant.settings.FeatureFlags
import com.orbit.assistant.task.TaskService

/**
 * \u7535\u8111\u8fde\u63a5\u6253\u5f00\u671f\u95f4\u7684\u524d\u53f0\u670d\u52a1:\u53ea\u4e3a\u8ba9\u8fdb\u7a0b\u5728\u540e\u53f0\u6d3b\u7740\u3001\u7aef\u53e3\u4e00\u76f4\u5f00\u7740;\u6536\u5230\u7684\u4efb\u52a1\u7167\u65e7\u4ea4\u7ed9 [TaskService] \u53bb\u8dd1\u3002
 * \u4efb\u52a1\u670d\u52a1\u6ca1\u4efb\u52a1\u65f6\u4f1a\u81ea\u5df1\u9000\u51fa,\u6240\u4ee5\u76d1\u542c\u4e0d\u653e\u5728\u5b83\u91cc\u9762\u3002\u5e38\u9a7b\u901a\u77e5\u4e0a\u80fd\u76f4\u63a5\u5173\u6389\u7535\u8111\u8fde\u63a5(\u4e24\u79cd\u90fd\u5173)\u3002
 * \u88ab\u7cfb\u7edf\u56de\u6536\u540e\u4f1a\u91cd\u5efa(START_STICKY);\u5f00\u5173\u90fd\u5173\u4e86\u5c31\u5f53\u573a\u9000\u51fa\u3002
 *
 * \u7535\u8111\u7ecf USB \u8c03\u8bd5\u6253\u5f00\u3001\u5173\u6389 USB \u65b9\u5f0f\u4e5f\u662f\u8d77\u8fd9\u4e2a\u670d\u52a1:\u6e05\u5355\u91cc\u5b83\u5bf9\u5916\u5f00\u653e,\u4f46\u8981\u6c42\u8c03\u7528\u65b9\u6301\u6709
 * INTERACT_ACROSS_USERS_FULL\u3002\u8fd9\u4e2a\u6743\u9650 shell \u6709,\u666e\u901a App \u62ff\u4e0d\u5230(\u53ea\u7ed9\u7cfb\u7edf\u7b7e\u540d\u548c\u5b89\u88c5\u5668,adb \u4e5f\u6388\u4e0d\u4e86),
 * \u6240\u4ee5\u53ea\u6709 `adb shell am start-foreground-service` \u8fd9\u6837\u4ee5 shell \u8eab\u4efd\u53d1\u8d77\u7684\u624d\u8d77\u5f97\u4e86;Orbit \u81ea\u5df1\u8d77\u4e0d\u53d7\u9650\u3002
 * \u4ee5\u524d\u53f0\u670d\u52a1\u7684\u65b9\u5f0f\u8d77:\u5b89\u5353 12 \u8d77\u540e\u53f0\u7684 App \u4e00\u822c\u4e0d\u80fd\u81ea\u5df1\u5f00\u524d\u53f0\u670d\u52a1,\u4f46\u7531 shell \u53d1\u8d77\u7684\u542f\u52a8\u4e0d\u5728\u6b64\u9650\u3002
 */
class McpService : Service() {
    private val runtime get() = (application as OrbitApp).mcp

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        TaskService.ensureChannels(this)
        val quitting = FeatureFlags.get(this).quitRequested()
        val applied = !quitting && runCatching { McpModes.apply(intent?.action, runtime.settings, runtime.usb, runtime.relaySettings) }
            .onFailure { Log.w("OrbitMcp", "could not update computer access settings", it) }.isSuccess
        // startForegroundService \u4e4b\u540e\u5fc5\u987b\u5c3d\u5feb\u8fdb\u524d\u53f0,\u54ea\u6015\u9a6c\u4e0a\u5c31\u8981\u9000\u51fa;\u7cfb\u7edf\u4e0d\u8ba9\u8fdb\u524d\u53f0\u65f6\u5c31\u6b64\u9000\u51fa,\u4e0d\u8ba9\u8fdb\u7a0b\u5d29
        val foreground = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(NOTIFICATION_ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else {
                startForeground(NOTIFICATION_ID, notification())
            }
        }.onFailure { Log.w("OrbitMcp", "computer access service could not enter the foreground", it) }.isSuccess
        val ready = foreground && !FeatureFlags.get(this).quitRequested() && applied && runCatching { runtime.sync() }
            .onFailure { Log.w("OrbitMcp", "could not start computer access", it) }.getOrDefault(false)
        if (!ready) {
            runtime.stopServer()
            runtime.usb.unpublish()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onDestroy() {
        runtime.stopServer()
        super.onDestroy()
    }

    private fun notification(): Notification {
        val port = runtime.settings.port
        val body = when {
            runtime.relaySettings.config.value.enabled -> R.string.relay_notif_body
            runtime.settings.enabled.value && runtime.usb.enabled.value -> R.string.mcp_notif_body_both
            runtime.usb.enabled.value -> R.string.mcp_notif_body_usb
            else -> R.string.mcp_notif_body
        }
        val open = TaskService.openApp(this)
        val off = PendingIntent.getService(this, 1, Intent(this, McpService::class.java).setAction(McpModes.ACTION_TURN_OFF),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return Notification.Builder(this, TaskService.CHANNEL_PROGRESS)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(tr(R.string.mcp_notif_title))
            .setContentText(tr(body, port))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(open)
            .addAction(Notification.Action.Builder(null, tr(R.string.mcp_turn_off), off).build())
            .build()
    }

    companion object {
        /** \u548c\u4efb\u52a1\u901a\u77e5(\u69fd\u4f4d\u7f16\u53f7\u3001\u7ed3\u679c\u7f16\u53f7\u6bb5)\u9519\u5f00\u3002 */
        private const val NOTIFICATION_ID = 30_001
    }
}
