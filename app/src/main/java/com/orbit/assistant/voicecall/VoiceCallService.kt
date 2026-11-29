package com.orbit.assistant.voicecall

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import com.orbit.assistant.R
import com.orbit.assistant.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select

/**
 * \u8bed\u97f3\u901a\u8bdd\u7684\u9ea6\u514b\u98ce\u578b\u524d\u53f0\u670d\u52a1:\u901a\u8bdd\u671f\u95f4\u6491\u4f4f\u8fdb\u7a0b,\u9000\u540e\u53f0\u9ea6\u514b\u98ce\u4e0d\u88ab\u6390\u65ad;ongoing \u901a\u77e5(CATEGORY_CALL)
 * \u5e26\u6302\u65ad\u52a8\u4f5c\u3002\u9501\u5c4f\u65f6\u4e0d\u6253\u5f00\u901a\u8bdd\u9875——\u901a\u77e5\u70b9\u51fb\u53ea\u628a App \u5e26\u5230\u524d\u53f0\u3002
 *
 * \u5355\u4f1a\u8bdd\u4e92\u65a5:\u540c\u4e00\u65f6\u523b\u53ea\u6258\u7ba1\u4e00\u901a [VoiceCallSession]\u3002[attach] \u5728\u5df2\u6709\u6d3b\u52a8\u4f1a\u8bdd(\u672a Ended)\u65f6**\u62d2**\u7b2c\u4e8c\u901a
 * (\u8fd4\u56de false,\u8c03\u7528\u65b9\u987b\u81ea\u884c\u9500\u6bc1\u65b0\u4f1a\u8bdd)——\u300c\u62d2\u300d\u8bed\u4e49\u4fdd\u8bc1\u4efb\u4e00\u65f6\u523b\u53ea\u6709\u4e00\u4e2a\u4f1a\u8bdd\u6301\u6709\u901a\u8bdd\u97f3\u9891
 * (VoiceCallAudio.requestCallAudio/abandonCallAudio \u7684\u591a\u4f1a\u8bdd\u4e92\u65a5\u9760\u8fd9\u5c42\u515c\u5e95)\u3002
 *
 * \u88c5\u914d(\u901a\u8bdd\u9875,Task 7):\u5efa\u4f1a\u8bdd → `attach(context, session)` \u8fd4\u56de true \u624d\u7b97\u5360\u4e0a;false \u7acb\u5373\u9500\u6bc1\u65b0\u4f1a\u8bdd\u3002
 * Android 14+ \u9ea6\u514b\u98ce\u578b\u524d\u53f0\u670d\u52a1\u53ea\u80fd\u5728 App \u524d\u53f0\u8d77,\u4e14 startForeground \u65f6 RECORD_AUDIO \u5df2\u6388\u4e88——
 * \u901a\u8bdd\u9875\u5728\u8bf7\u6c42\u6743\u9650\u901a\u8fc7\u540e\u624d\u5efa\u4f1a\u8bdd,\u987a\u5e8f\u5929\u7136\u6ee1\u8db3\u3002
 */
class VoiceCallService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val hangupRequests = Channel<Unit>(Channel.CONFLATED)
    private var raceJob: Job? = null
    private var session: VoiceCallSession? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_HANGUP) {
            hangupRequests.trySend(Unit)
            if (session == null) stopSelf(startId)
            return START_NOT_STICKY
        }
        val call = synchronized(companionLock) {
            val pending = pendingSession
            pendingSession = null
            pending
        }
        if (call == null || session != null) {
            // \u91cd\u590d start / \u65e0\u5f85\u6258\u7ba1\u4f1a\u8bdd:\u6ca1\u4e8b\u53ef\u5e72;\u5df2\u6709\u4f1a\u8bdd\u5728\u8dd1\u5219\u4fdd\u6301\u73b0\u72b6
            if (session == null) stopSelf(startId)
            return START_NOT_STICKY
        }
        val promoted = runCatching {
            if (Build.VERSION.SDK_INT >= 30) {
                startForeground(NOTIFICATION_ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
            } else {
                startForeground(NOTIFICATION_ID, notification())
            }
        }.isSuccess
        if (!promoted) {
            // \u63d0\u4e0d\u524d\u53f0\u5c31\u6ca1\u8d44\u683c\u4fdd\u6d3b:\u628a\u4f1a\u8bdd\u8fd8\u7ed9\u8c03\u7528\u65b9\u7684\u751f\u547d\u5468\u671f(\u524d\u53f0\u65f6\u901a\u8bdd\u7167\u5e38,\u9000\u540e\u53f0\u7531\u7cfb\u7edf\u9759\u97f3\u8def\u5f84\u515c\u51fa MicSilent)
            synchronized(companionLock) { if (activeSession === call) activeSession = null }
            stopSelf(startId)
            return START_NOT_STICKY
        }
        session = call
        // \u6e05\u6389\u4e0a\u4e00\u901a\u7535\u8bdd\u6b8b\u7559\u7684\u6302\u65ad\u70b9\u51fb,\u522b\u8ba9\u65e7\u4fe1\u53f7\u6302\u65ad\u65b0\u4f1a\u8bdd
        while (hangupRequests.tryReceive().isSuccess) Unit
        raceSessionEnd(call)
        return START_NOT_STICKY
    }

    /** select \u7ade\u901f:\u901a\u8bdd\u534f\u7a0b\u81ea\u5df1\u8d70\u5230\u7ec8\u6001,\u4e0e\u901a\u77e5\u6302\u65ad,\u8c01\u5148\u5230\u542c\u8c01\u7684\u3002 */
    private fun raceSessionEnd(call: VoiceCallSession) {
        raceJob = scope.launch {
            val endedNaturally = async { call.state.first { it is VoiceCallState.Ended } }
            val notified = async { hangupRequests.receive() }
            val fromNotification = select {
                endedNaturally.onAwait { false }
                notified.onAwait { true }
            }
            endedNaturally.cancel()
            notified.cancel()
            if (fromNotification) call.end(EndReason.Notification)
            detach(call)
        }
    }

    private fun detach(call: VoiceCallSession) {
        synchronized(companionLock) { if (activeSession === call) activeSession = null }
        // \u65e7\u4f1a\u8bdd\u7684\u6536\u5c3e\u665a\u4e8e\u65b0\u4f1a\u8bdd\u63a5\u73ed:\u524d\u53f0\u72b6\u6001\u4e0e\u901a\u77e5\u5df2\u5c5e\u4e8e\u65b0\u4f1a\u8bdd,\u65e7\u4f1a\u8bdd\u53ea\u8fd8\u5751\u4f4d,\u4e0d\u52a8\u670d\u52a1
        if (session !== call) return
        session = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        raceJob?.cancel()
        val call = session
        session = null
        synchronized(companionLock) { if (activeSession === call) activeSession = null }
        // \u670d\u52a1\u88ab\u7cfb\u7edf\u6536\u6389\u800c\u901a\u8bdd\u8fd8\u6d3b\u7740:\u843d\u7ec8\u6001\u91ca\u653e\u97f3\u9891,\u4e0d\u7559\u6ca1\u4eba\u7ba1\u7684\u5b64\u513f\u901a\u8bdd
        if (call != null && call.state.value !is VoiceCallState.Ended) call.end(EndReason.Hangup)
        scope.cancel()
        super.onDestroy()
    }

    private fun notification(): Notification {
        val manager = checkNotNull(getSystemService(NotificationManager::class.java))
        manager.createNotificationChannel(NotificationChannel(CHANNEL, getString(R.string.voicecall_notification_channel), NotificationManager.IMPORTANCE_LOW).apply {
            setSound(null, null)
            enableVibration(false)
            setShowBadge(false)
        })
        // \u9501\u5c4f\u4e0d\u5f00\u901a\u8bdd\u9875:\u70b9\u51fb\u53ea\u628a App \u5e26\u5230\u524d\u53f0,\u901a\u8bdd\u9875\u7531 App \u5185\u7684\u72b6\u6001\u81ea\u5df1\u51b3\u5b9a\u663e\u9690
        val open = PendingIntent.getActivity(
            this, NOTIFICATION_ID, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val hangup = PendingIntent.getService(
            this, NOTIFICATION_ID, Intent(this, VoiceCallService::class.java).setAction(ACTION_HANGUP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.sym_action_call)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(getString(R.string.voicecall_notification_ongoing))
            .setContentIntent(open)
            .setCategory(Notification.CATEGORY_CALL)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .apply {
                if (Build.VERSION.SDK_INT >= 31) setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
                addAction(Notification.Action.Builder(null, getString(R.string.voicecall_hangup), hangup).build())
            }
            .build()
    }

    companion object {
        const val CHANNEL = "orbit_voice_call"
        private const val ACTION_START = "com.orbit.assistant.voicecall.START"
        private const val ACTION_HANGUP = "com.orbit.assistant.voicecall.HANGUP"
        private const val NOTIFICATION_ID = 90_119

        private val companionLock = Any()

        /** \u5df2\u5360\u4f4d\u7684\u6d3b\u52a8\u4f1a\u8bdd(\u53ef\u80fd\u8fd8\u6ca1\u88ab\u670d\u52a1\u9886\u8d70)\u3002 */
        @Volatile private var activeSession: VoiceCallSession? = null

        /** \u7b49\u670d\u52a1 onStartCommand \u9886\u8d70\u7684\u4f1a\u8bdd;attach \u4e0e\u670d\u52a1\u542f\u52a8\u4e4b\u95f4\u7684\u4ea4\u63a5\u7bb1\u3002 */
        @Volatile private var pendingSession: VoiceCallSession? = null

        /**
         * \u5360\u4f1a\u8bdd\u5751\u4f4d\u5e76\u62c9\u8d77\u524d\u53f0\u670d\u52a1\u3002\u5df2\u6709\u6d3b\u52a8\u4f1a\u8bdd(\u672a Ended)\u65f6\u62d2\u7b2c\u4e8c\u901a,\u8fd4\u56de false,
         * \u8c03\u7528\u65b9\u987b\u7acb\u5373\u9500\u6bc1\u81ea\u5df1\u65b0\u5efa\u7684\u4f1a\u8bdd(end(EndReason.Hangup) \u6216\u4efb\u5176\u6536\u5c3e)\u3002
         * startForegroundService \u629b\u5f02\u5e38(\u5982\u540e\u53f0\u542f\u52a8\u88ab\u62d2)\u65f6\u5751\u4f4d\u56de\u6eda,\u5f02\u5e38\u539f\u6837\u4e0a\u629b\u3002
         */
        fun attach(context: Context, session: VoiceCallSession): Boolean {
            synchronized(companionLock) {
                val current = activeSession
                if (current != null && current.state.value !is VoiceCallState.Ended) return false
                activeSession = session
                pendingSession = session
            }
            try {
                context.startForegroundService(Intent(context, VoiceCallService::class.java).setAction(ACTION_START))
            } catch (error: RuntimeException) {
                synchronized(companionLock) {
                    if (activeSession === session) activeSession = null
                    if (pendingSession === session) pendingSession = null
                }
                throw error
            }
            return true
        }
    }
}
