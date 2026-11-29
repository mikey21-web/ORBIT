package com.orbit.assistant.cap.phone.setup

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import com.orbit.assistant.R
import com.orbit.assistant.core.device.shell.BuiltinShellFix
import com.orbit.assistant.core.device.shell.BuiltinShellStatus
import com.orbit.assistant.core.device.shell.PairingChannelHealth
import com.orbit.assistant.core.device.shell.PairingDiscovery
import com.orbit.assistant.core.device.shell.PhoneSetupFlow
import com.orbit.assistant.ui.MainActivity
import com.orbit.assistant.settings.ui.PhoneSetupCopy
import com.orbit.assistant.setup.PairingCodeReceiver

/** \u914d\u5bf9\u901a\u77e5\u6b64\u523b\u8be5\u663e\u793a\u4ec0\u4e48\u3002 */
sealed interface PairingNotice {
    /**
     * \u5e26\u8f93\u5165\u6846\u7684\u300c\u8f93\u5165\u914d\u5bf9\u7801\u300d;[error] \u662f\u4e0a\u4e00\u6b21\u6ca1\u6210\u529f\u7684\u539f\u56e0\u548c\u600e\u4e48\u529e,\u8f93\u5165\u6846\u7167\u6837\u7559\u7740\u3002
     * [quiet] \u4e3a\u771f\u65f6\u53ea\u653e\u8fdb\u901a\u77e5\u680f\u3001\u4e0d\u54cd\u4e0d\u5f39:\u8fd8\u6ca1\u627e\u5230\u914d\u5bf9\u7a97\u53e3\u65f6\u5148\u5907\u597d(\u89c1 [of])\u3002
     */
    data class EnterCode(val port: Int?, val error: String? = null, val quiet: Boolean = false) : PairingNotice
    data object Working : PairingNotice
    data object Done : PairingNotice
    /** \u914d\u5bf9\u540e\u6ca1\u80fd\u8fde\u4e0a:\u56de Orbit \u770b\u600e\u4e48\u5904\u7406\u3002 */
    data class Problem(val title: String) : PairingNotice

    companion object {
        /**
         * \u53ea\u5728\u7528\u6237\u6b63\u5728\u914d\u5bf9\u7684\u8fd9\u6bb5\u65f6\u95f4\u91cc\u7528([PairingCoordinator] \u5f00\u7740\u65f6)\u3002\u627e\u5230\u914d\u5bf9\u7a97\u53e3\u624d\u5f39\u8f93\u5165\u6846;
         * \u8fd8\u5728\u627e\u65f6\u5148\u5728\u901a\u77e5\u680f\u91cc\u9759\u9759\u653e\u4e00\u4e2a(\u4e0d\u5e26\u7aef\u53e3,\u914d\u5bf9\u65f6\u518d\u627e):\u7cfb\u7edf\u53ef\u80fd\u5728\u5207\u5230\u7cfb\u7edf\u8bbe\u7f6e\u540e\u51bb\u7ed3\u540e\u53f0\u7684 Orbit,
         * \u7b49\u627e\u5230\u7a97\u53e3\u518d\u53d1\u5c31\u53d1\u4e0d\u51fa\u53bb\u4e86,\u7528\u6237\u4e0b\u62c9\u901a\u77e5\u680f\u8981\u80fd\u627e\u5230\u5b83;
         * \u914d\u5bf9\u9636\u6bb5\u7684\u5931\u8d25(\u7801\u4e0d\u5bf9\u3001\u8fc7\u671f\u3001\u7a97\u53e3\u5173\u4e86)\u7559\u5728\u901a\u77e5\u91cc\u91cd\u586b;\u8981\u91cd\u65b0\u914d\u5bf9\u7684\u5931\u8d25(\u914d\u5bf9\u5931\u6548)\u627e\u5230\u914d\u5bf9\u7a97\u53e3\u540e\u4e5f\u7ed9\u8f93\u5165\u6846,
         * \u548c\u65e0\u969c\u788d\u8bfb\u7801\u8ba4\u7684\u4e00\u6837(PairingScreen.attempt),\u8fd8\u5728\u627e\u65f6\u540c\u6837\u5148\u9759\u9759\u5907\u597d;\u522b\u7684\u5931\u8d25\u8bf7\u7528\u6237\u56de Orbit\u3002
         */
        fun of(status: BuiltinShellStatus, discovery: PairingDiscovery): PairingNotice? {
            val port = (discovery as? PairingDiscovery.Found)?.port
            return when (status) {
                BuiltinShellStatus.Running -> Done
                BuiltinShellStatus.Connecting -> Working
                // \u7528\u6237\u6682\u505c\u4e86 Orbit:\u4e0d\u5f39\u914d\u5bf9\u7801\u901a\u77e5\u3002
                BuiltinShellStatus.Paused -> null
                is BuiltinShellStatus.Failed -> when {
                    status.reason.duringPairing -> EnterCode(port, PhoneSetupCopy.notifyRetry(status.reason))
                    status.fix == BuiltinShellFix.RePair && port != null -> EnterCode(port)
                    status.fix == BuiltinShellFix.RePair && discovery == PairingDiscovery.Searching -> EnterCode(null, quiet = true)
                    else -> Problem(PhoneSetupCopy.failure(status.reason).title)
                }
                BuiltinShellStatus.NotPaired, BuiltinShellStatus.WirelessDebuggingOff -> when (discovery) {
                    is PairingDiscovery.Found -> EnterCode(discovery.port)
                    PairingDiscovery.Searching -> EnterCode(null, quiet = true)
                    PairingDiscovery.Idle -> null
                }
            }
        }

        /** \u65e0\u969c\u788d\u5728\u8bfb\u914d\u5bf9\u7801\u65f6,\u586b\u7801\u901a\u77e5\u665a\u8fd9\u4e48\u4e45\u518d\u5f39,\u591a\u534a\u5df2\u7ecf\u914d\u4e0a\u4e86,\u4e0d\u6253\u6270\u3002 */
        const val AUTO_READ_GRACE_MS = 5_000L
        /** \u586b\u7801\u901a\u77e5\u5f39\u51fa\u540e\u6ca1\u4eba\u586b,\u4f9d\u6b21\u9694\u8fd9\u4e48\u4e45\u518d\u5f39\u4e00\u6b21;\u6700\u591a [MAX_REALERTS] \u6b21,\u4e0d\u5237\u5c4f\u3002 */
        val REALERT_MS = listOf(8_000L, 20_000L, 40_000L)
        val MAX_REALERTS = REALERT_MS.size

        /** \u53d1\u51fa [notice] \u524d\u7b49\u591a\u4e45\u3002\u65e0\u969c\u788d\u6ca1\u5f00\u65f6\u627e\u5230\u914d\u5bf9\u7a97\u53e3\u5c31\u5f39,\u4e0d\u7b49;\u9759\u9759\u5907\u597d\u7684\u90a3\u4e2a\u4e5f\u4e0d\u7b49(\u8981\u8d76\u5728\u8fdb\u7a0b\u88ab\u51bb\u7ed3\u4e4b\u524d)\u3002 */
        fun delayBefore(notice: PairingNotice, autoRead: Boolean): Long =
            if (notice is EnterCode && autoRead && !notice.quiet) AUTO_READ_GRACE_MS else 0L

        /** \u5df2\u7ecf\u518d\u63d0\u9192\u8fc7 [sent] \u6b21,\u4e0b\u4e00\u6b21\u9694\u591a\u4e45;null \u8868\u793a\u4e0d\u518d\u63d0\u9192\u3002 */
        fun realertAfter(notice: PairingNotice, sent: Int): Long? = if (notice is EnterCode && !notice.quiet) REALERT_MS.getOrNull(sent) else null

        /**
         * [PairingCoordinator] \u8ddf\u7740\u72b6\u6001\u66f4\u65b0\u901a\u77e5\u65f6\u7684\u4e00\u6b21\u8ba1\u7b97:\u8fd9\u65f6\u8be5\u663e\u793a\u54ea\u6761,\u663e\u793a\u5b8c\u662f\u5426\u4e0d\u518d\u8ddf\u3002
         * \u586b\u4e86\u7801\u3001\u914d\u5bf9\u8fd8\u6ca1\u5f00\u59cb([submitted])\u65f6\u4e00\u5f8b\u662f\u300c\u6b63\u5728\u914d\u5bf9\u300d,\u4e5f\u4e0d\u5728\u8fd9\u65f6\u7ed3\u675f(\u52a9\u624b\u539f\u672c\u5c31\u5728\u8fd0\u884c\u4e5f\u4e00\u6837,\u914d\u5bf9\u5f00\u59cb\u540e\u72b6\u6001\u8fd8\u4f1a\u53d8);
         * \u300c\u91cd\u65b0\u914d\u5bf9\u300d\u65f6\u8fd0\u884c\u4e2d\u7684\u65e7\u72b6\u6001\u4e0d\u7b97\u914d\u597d([PhoneSetupFlow.effectiveStatus]),\u52a9\u624b\u5728\u8fd0\u884c\u3001\u53c8\u4e0d\u5728\u91cd\u65b0\u914d\u5bf9\u624d\u7ed3\u675f\u3002
         */
        fun follow(
            status: BuiltinShellStatus,
            discovery: PairingDiscovery,
            repairing: Boolean,
            submitted: Boolean,
            paused: Boolean = false,
        ): Pair<PairingNotice?, Boolean> =
            if (paused) null to true
            else if (submitted) Working to false
            else of(PhoneSetupFlow.effectiveStatus(status, repairing), discovery) to (status == BuiltinShellStatus.Running && !repairing)
    }
}

/** \u7cfb\u7edf\u91cc\u5df2\u6709\u7684\u4e00\u4e2a\u914d\u5bf9\u9891\u9053;[userSet] \u662f\u7528\u6237\u81ea\u5df1\u6539\u8fc7\u5b83\u7684\u91cd\u8981\u7a0b\u5ea6\u3002 */
data class ChannelSnapshot(val id: String, val importance: Int, val userSet: Boolean)

/** \u914d\u5bf9\u9891\u9053\u600e\u4e48\u5904\u7406:[Create] \u65b0\u5efa [id](\u9ad8\u4f18\u5148\u7ea7);[Use] \u7528\u5df2\u6709\u7684 [id],[health] \u662f\u5b83\u73b0\u5728\u7684\u6837\u5b50\u3002 */
sealed interface ChannelPlan {
    val id: String
    val health: PairingChannelHealth

    data class Create(override val id: String) : ChannelPlan {
        override val health: PairingChannelHealth get() = PairingChannelHealth.Ready
    }

    data class Use(override val id: String, override val health: PairingChannelHealth) : ChannelPlan
}

/**
 * \u914d\u5bf9\u9891\u9053\u7684\u9009\u62e9(\u7eaf\u51fd\u6570,\u4fbf\u4e8e\u6d4b\u8bd5)\u3002\u9891\u9053\u7684\u91cd\u8981\u7a0b\u5ea6\u5efa\u597d\u540e App \u6539\u4e0d\u4e86:
 * \u65e7\u7248\u672c\u5efa\u5f97\u4e0d\u591f\u9ad8\u3001\u7528\u6237\u4e5f\u6ca1\u52a8\u8fc7,\u5c31\u6362\u4e00\u4e2a\u65b0 id \u91cd\u5efa;\u7528\u6237\u81ea\u5df1\u8c03\u4f4e\u6216\u5173\u6389\u7684\u4e0d\u6539\u56de\u53bb,\u4ea4\u7ed9\u5f15\u5bfc\u9875\u63d0\u793a\u3002
 */
object PairingChannel {
    /** \u7528\u8fc7\u7684\u9891\u9053 id,\u8d8a\u5f80\u540e\u8d8a\u65b0;\u65b0\u88c5\u7684\u76f4\u63a5\u7528\u6700\u540e\u4e00\u4e2a\u3002 */
    val IDS = listOf("pairing_code", "pairing_alert")
    /** \u66f4\u65e9\u7248\u672c\u7684\u9891\u9053,\u89c1\u5230\u5c31\u5220,\u514d\u5f97\u8bbe\u7f6e\u91cc\u591a\u4e00\u9879\u3002 */
    const val LEGACY = "pairing"

    fun plan(existing: List<ChannelSnapshot>): ChannelPlan {
        val current = existing.filter { it.id in IDS }.maxByOrNull { IDS.indexOf(it.id) }
            ?: return ChannelPlan.Create(IDS.last())
        val newer = IDS.getOrNull(IDS.indexOf(current.id) + 1)
        return when {
            current.importance == NotificationManager.IMPORTANCE_NONE -> ChannelPlan.Use(current.id, PairingChannelHealth.Off)
            current.importance >= NotificationManager.IMPORTANCE_HIGH -> ChannelPlan.Use(current.id, PairingChannelHealth.Ready)
            current.userSet -> ChannelPlan.Use(current.id, PairingChannelHealth.Lowered)
            newer != null -> ChannelPlan.Create(newer)
            else -> ChannelPlan.Use(current.id, PairingChannelHealth.Lowered)
        }
    }
}

/**
 * \u914d\u5bf9\u901a\u77e5:\u9ad8\u4f18\u5148\u7ea7\u3001\u5e26\u58f0\u97f3\u548c\u632f\u52a8(\u52ff\u6270\u65f6\u542c\u7cfb\u7edf\u7684),\u5728\u7cfb\u7edf\u8bbe\u7f6e\u7684\u914d\u5bf9\u7a97\u53e3\u4e0a\u65b9\u5f39\u51fa\u6765;
 * \u8f93\u5165\u6846\u7528 RemoteInput,\u7528\u6237\u4e0d\u7528\u79bb\u5f00\u914d\u5bf9\u7a97\u53e3\u3002\u8f93\u5165\u7684\u7801\u4ea4\u7ed9 [PairingCodeInput]\u3002
 */
object PairingNotifier {
    const val KEY_CODE = "pairing_code"
    const val EXTRA_PORT = "pairing_port"
    private const val ID = 4401
    private const val DONE_TIMEOUT_MS = 8_000L
    /** \u586b\u7801\u901a\u77e5\u6700\u591a\u7559\u8fd9\u4e48\u4e45(\u548c\u627e\u914d\u5bf9\u7a97\u53e3\u7684\u65f6\u957f\u4e00\u6837),App \u88ab\u6740\u4e86\u4e5f\u4e0d\u4f1a\u4e00\u76f4\u6302\u7740\u3002 */
    private const val INPUT_TIMEOUT_MS = 10 * 60_000L
    private const val TAG = "OrbitPairing"
    /**
     * \u9759\u9759\u5907\u597d\u7684\u586b\u7801\u901a\u77e5\u5355\u653e\u4e00\u7ec4\u3001\u53ea\u8ba9\u7ec4\u6458\u8981\u51fa\u58f0:\u7ec4\u91cc\u6ca1\u6709\u6458\u8981,\u5b83\u5c31\u4e0d\u54cd\u4e0d\u5f39(minSdk 30 \u4e0a\u7684\u9759\u97f3\u529e\u6cd5,
     * \u548c AndroidX \u7684 setSilent \u5728\u65e7\u7cfb\u7edf\u4e0a\u7684\u505a\u6cd5\u4e00\u6837)\u3002\u4e0d\u53e6\u5efa\u4f4e\u4f18\u5148\u7ea7\u9891\u9053:\u6709\u7684\u7cfb\u7edf\u628a\u4f4e\u4f18\u5148\u7ea7\u901a\u77e5\u6298\u8fdb\u300c\u4e0d\u91cd\u8981\u7684\u901a\u77e5\u300d,\u4e0d\u597d\u627e\u3002
     */
    private const val QUIET_GROUP = "pairing_quiet"

    /** \u786e\u4fdd\u6709\u4e00\u4e2a\u914d\u5bf9\u9891\u9053,\u8fd4\u56de\u8981\u7528\u7684\u90a3\u4e2a(\u5f15\u5bfc\u9875\u636e\u6b64\u63d0\u793a\u3001\u6253\u5f00\u5b83\u7684\u8bbe\u7f6e\u9875)\u3002 */
    fun ensureChannel(context: Context): ChannelPlan {
        val nm = context.getSystemService(NotificationManager::class.java)
        val existing = PairingChannel.IDS.mapNotNull { id ->
            nm.getNotificationChannel(id)?.let { ChannelSnapshot(id, it.importance, it.hasUserSetImportance()) }
        }
        val plan = PairingChannel.plan(existing)
        if (plan is ChannelPlan.Create) {
            nm.createNotificationChannel(
                NotificationChannel(plan.id, PhoneSetupCopy.CHANNEL_NAME, NotificationManager.IMPORTANCE_HIGH).apply {
                    enableVibration(true)
                    setShowBadge(false)
                },
            )
        }
        (PairingChannel.IDS + PairingChannel.LEGACY).filter { it != plan.id }.forEach { id ->
            if (nm.getNotificationChannel(id) != null) nm.deleteNotificationChannel(id)
        }
        return plan
    }

    fun show(context: Context, notice: PairingNotice) {
        val nm = context.getSystemService(NotificationManager::class.java)
        val channel = ensureChannel(context).id
        val open = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val b = Notification.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_notification)
            .setCategory(Notification.CATEGORY_STATUS)
            .setContentIntent(open)
        when (notice) {
            is PairingNotice.EnterCode -> {
                val input = RemoteInput.Builder(KEY_CODE).setLabel(PhoneSetupCopy.NOTIFY_INPUT_LABEL).setAllowFreeFormInput(true).build()
                // RemoteInput \u8981\u5f80 Intent \u91cc\u586b\u7ed3\u679c,\u5fc5\u987b\u662f\u53ef\u53d8\u7684
                val reply = PendingIntent.getBroadcast(
                    context, 1,
                    Intent(context, PairingCodeReceiver::class.java).apply { notice.port?.let { putExtra(EXTRA_PORT, it) } },
                    PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                )
                val action = Notification.Action.Builder(null, PhoneSetupCopy.NOTIFY_ACTION, reply)
                    .addRemoteInput(input)
                    .setAllowGeneratedReplies(false)
                    .setSemanticAction(Notification.Action.SEMANTIC_ACTION_REPLY)
                // \u9501\u7740\u5c4f\u4e5f\u80fd\u76f4\u63a5\u586b,\u4e0d\u5148\u8981\u6c42\u89e3\u9501
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) action.setAuthenticationRequired(false)
                val text = notice.error ?: PhoneSetupCopy.NOTIFY_ENTER_TEXT
                b.setContentTitle(PhoneSetupCopy.NOTIFY_ENTER_TITLE)
                    .setContentText(text)
                    .setStyle(Notification.BigTextStyle().bigText(text))
                    .setOngoing(true)
                    // \u6bcf\u6b21\u53d1\u90fd\u8981\u54cd\u94c3\u3001\u5f39\u51fa,\u5305\u62ec\u6ca1\u4eba\u586b\u65f6\u7684\u518d\u6b21\u63d0\u9192\u548c\u586b\u9519\u540e\u7684\u63d0\u793a
                    .setOnlyAlertOnce(false)
                    .setTimeoutAfter(INPUT_TIMEOUT_MS)
                    .addAction(action.build())
                if (notice.port != null) b.setSubText(PhoneSetupCopy.NOTIFY_WINDOW_FOUND)
            }
            PairingNotice.Working -> b.setContentTitle(PhoneSetupCopy.NOTIFY_WORKING).setOngoing(true).setOnlyAlertOnce(true)
                .setProgress(0, 0, true)
            PairingNotice.Done -> b.setContentTitle(PhoneSetupCopy.NOTIFY_DONE_TITLE).setContentText(PhoneSetupCopy.NOTIFY_DONE_TEXT)
                .setAutoCancel(true).setOnlyAlertOnce(true).setTimeoutAfter(DONE_TIMEOUT_MS)
            is PairingNotice.Problem -> b.setContentTitle(notice.title).setContentText(PhoneSetupCopy.NOTIFY_PROBLEM_TEXT).setAutoCancel(true)
        }
        // \u9759\u9759\u5907\u597d\u7684\u90a3\u4e2a:\u653e\u8fdb\u901a\u77e5\u680f,\u4e0d\u54cd\u4e0d\u5f39(\u9ad8\u4f18\u5148\u7ea7\u9891\u9053\u4e0a\u4e5f\u662f,minSdk 30 \u6ca1\u6709 setSilent)
        if (notice is PairingNotice.EnterCode && notice.quiet) b.setOnlyAlertOnce(true).setGroup(QUIET_GROUP).setGroupAlertBehavior(Notification.GROUP_ALERT_SUMMARY)
        // \u6ca1\u5141\u8bb8\u901a\u77e5\u65f6\u7cfb\u7edf\u4f1a\u4e22\u6389\u5b83;\u5f15\u5bfc\u9875\u5728\u914d\u5bf9\u8fd9\u4e00\u6b65\u5148\u8bf7\u7528\u6237\u5141\u8bb8
        runCatching { nm.notify(ID, b.build()) }.onFailure { Log.w(TAG, "pairing notification not posted", it) }
        // \u53d1\u51fa\u53bb\u4e86\u4e5f\u53ef\u80fd\u4e0d\u5f39:\u603b\u5f00\u5173\u3001\u9891\u9053\u7684\u91cd\u8981\u7a0b\u5ea6\u90fd\u8bb0\u4e00\u53e5(\u5382\u5546\u53e6\u5916\u7684\u300c\u60ac\u6d6e\u901a\u77e5\u300d\u5f00\u5173\u8bfb\u4e0d\u5230)
        if (!nm.areNotificationsEnabled()) Log.w(TAG, "notifications are off for Orbit; the pairing notice is dropped")
        else nm.getNotificationChannel(channel)?.let { if (it.importance < NotificationManager.IMPORTANCE_HIGH) Log.i(TAG, "pairing channel importance ${it.importance}; it won't pop up") }
    }

    fun cancel(context: Context) {
        context.getSystemService(NotificationManager::class.java).cancel(ID)
    }
}
