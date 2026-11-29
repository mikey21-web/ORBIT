package com.orbit.assistant.task

import com.orbit.assistant.i18n.tr
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import com.orbit.assistant.OrbitApp
import com.orbit.assistant.R
import com.orbit.assistant.chat.ConversationStore
import com.orbit.assistant.core.agent.Turn
import com.orbit.assistant.ui.MainActivity
import com.orbit.assistant.core.trigger.Scheduled
import com.orbit.assistant.core.trigger.TriggerDefinition
import com.orbit.assistant.core.trigger.TriggerEngine
import com.orbit.assistant.core.trigger.ConditionOutcome
import com.orbit.assistant.core.trigger.TriggerSnapshot
import com.orbit.assistant.core.trigger.TriggerWindowState
import com.orbit.assistant.core.trigger.rescheduledTo
import com.orbit.assistant.core.trigger.EditedSchedule
import com.orbit.assistant.core.trigger.afterCheck
import com.orbit.assistant.core.trigger.conditionCheckGoal
import com.orbit.assistant.core.trigger.revertFire
import com.orbit.assistant.core.run.PauseFlag
import com.orbit.assistant.settings.FeatureFlags
import com.orbit.assistant.settings.OrbitPause
import java.io.File
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** \u5b89\u5353\u95f9\u949f\u7684\u8584\u58f3\uff1b\u65f6\u95f4\u4e0e\u53bb\u91cd\u7531\u6301\u4e45\u5316 TriggerStore \u51b3\u5b9a\uff0c\u95f9\u949f\u5e7f\u64ad\u53ef\u4ee5\u91cd\u590d\u6765\u3002 */
object TriggerRuntime {
    private var recovered = false
    /** \u5b58\u4e0b\u5e76\u5e03\u7f6e\u95f9\u949f;\u7cfb\u7edf\u6ca1\u51c6\u8bb8\u51c6\u65f6\u95f9\u949f(\u5230\u70b9\u53ef\u80fd\u4e0d\u51c6\u65f6\u6216\u8d77\u4e0d\u6765)\u65f6\u5f15\u5bfc\u7528\u6237\u53bb\u5f00\u4e00\u6b21,\u7ed3\u679c\u91cc\u7167\u5b9e\u8bf4\u6709\u6ca1\u6709\u63d0\u793a\u5230\u3002 */
    @Synchronized fun schedule(context: Context, definition: TriggerDefinition, replaceExisting: Boolean = false): Scheduled {
        val store = store(context)
        if (replaceExisting) check(store.edit(definition)) { tr(R.string.trigger_deleted) }
        else store.upsert(definition)
        engine(context, store).rearm(System.currentTimeMillis())
        val granted = canScheduleExactly(context)
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        // \u53ea\u6709\u901a\u77e5\u771f\u7684\u53d1\u51fa\u53bb\u4e86\u624d\u7b97\u63d0\u793a\u8fc7;\u6ca1\u53d1\u51fa\u53bb\u4e0b\u6b21\u518d\u8bd5
        val notified = ExactAlarmGuide.shouldPrompt(granted, prefs.getBoolean(PROMPTED, false)) && promptExactAlarm(context)
        if (notified) prefs.edit().putBoolean(PROMPTED, true).apply()
        return Scheduled(granted, notified)
    }

    /** \u6a21\u578b\u7f16\u8f91\u4ecd\u9650\u672c\u5bf9\u8bdd\uff1b\u5728\u540c\u4e00\u9501\u5185\u590d\u6838\u540e\u4fdd\u5b58\uff0c\u4e0d\u80fd\u628a\u5df2\u5220\u9664\u6216\u6362\u4e86\u5f52\u5c5e\u7684\u8ba1\u5212\u5199\u56de\u6765\u3002 */
    @Synchronized fun edit(context: Context, threadId: String, id: String,
        change: (TriggerDefinition) -> TriggerDefinition): EditedSchedule? {
        val current = store(context).get(id)?.takeIf { it.threadId == threadId } ?: return null
        val plan = change(current)
        if (plan.id != id || plan.threadId != threadId) return null
        return EditedSchedule(plan, schedule(context, plan, replaceExisting = true))
    }

    /** \u7cfb\u7edf\u7684\u300c\u95f9\u949f\u548c\u63d0\u9192\u300d\u6388\u6743\u9875(\u5b89\u5353 12 \u8d77)\u3002 */
    fun exactAlarmSettings(context: Context): Intent =
        Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /** \u7b2c\u4e00\u6b21\u6ca1\u6709\u6743\u9650\u5c31\u5efa\u4e86\u5b9a\u65f6\u4efb\u52a1:\u53d1\u4e00\u6761\u901a\u77e5,\u70b9\u5f00\u5c31\u662f\u6388\u6743\u9875(\u4efb\u52a1\u5728\u540e\u53f0\u8dd1,\u4e0d\u76f4\u63a5\u8df3\u9875\u9762)\u3002\u8fd4\u56de\u901a\u77e5\u6709\u6ca1\u6709\u53d1\u51fa\u53bb\u3002 */
    private fun promptExactAlarm(context: Context): Boolean {
        val notifications = context.getSystemService(NotificationManager::class.java)
        if (!notifications.areNotificationsEnabled()) return false
        TaskService.ensureChannels(context)
        val open = PendingIntent.getActivity(context, PROMPTED.hashCode(), exactAlarmSettings(context),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return runCatching { notifications.notify(PROMPTED.hashCode(), Notification.Builder(context, TaskService.CHANNEL_RESULT)
            .setSmallIcon(R.drawable.ic_notification).setContentTitle(ExactAlarmGuide.TITLE)
            .setContentText(ExactAlarmGuide.BODY).setStyle(Notification.BigTextStyle().bigText(ExactAlarmGuide.BODY))
            .setContentIntent(open).setAutoCancel(true).build()) }
            .onFailure { Log.w("OrbitTrigger", "exact alarm prompt failed", it) }.isSuccess
    }

    @Synchronized fun rearm(context: Context) {
        if (FeatureFlags.get(context).quitRequested()) arm(context, null)
        else engine(context, store(context)).rearm(System.currentTimeMillis())
    }

    /** \u5b8c\u5168\u9000\u51fa\u65f6\u53ea\u64a4\u7cfb\u7edf\u95f9\u949f,\u4e0d\u6539\u8ba1\u5212\u4e0e\u5f85\u5904\u7406\u8d26\u672c;\u4e0b\u6b21\u6253\u5f00 App \u7531 [rearm] \u63a5\u7740\u6392\u3002 */
    @Synchronized fun suspendAlarms(context: Context) = arm(context, null)

    @Synchronized fun fire(context: Context) {
        // \u5df2\u53d1\u51fa\u7684\u5e7f\u64ad\u53ef\u80fd\u665a\u4e8e\u9000\u51fa\u5230\u8fbe:\u4e0d\u8981\u8ba4\u9886\u65f6\u6bb5,\u4e5f\u4e0d\u8981\u53d1\u63d0\u9192,\u91cd\u65b0\u6253\u5f00\u540e\u4ecd\u53ef\u6309\u539f\u8d26\u672c\u6062\u590d
        if (FeatureFlags.get(context).quitRequested()) {
            arm(context, null)
            return
        }
        engine(context, store(context)).fire(System.currentTimeMillis())
    }

    /** \u8bbe\u5907\u65f6\u533a\u53d8\u5316\u540e,\u8ddf\u968f\u65e7\u8bbe\u5907\u65f6\u533a\u7684\u5f53\u5730\u65f6\u95f4\u8ba1\u5212\u91cd\u7b97\u5230\u65b0\u65f6\u533a;\u663e\u5f0f\u9489\u4e86\u5176\u4ed6\u65f6\u533a\u7684\u4e0d\u52a8\u3002\u6ca1\u6709\u57fa\u7ebf(\u9996\u6b21\u4f7f\u7528)\u5c31\u53ea\u8bb0\u4e0b\u5f53\u524d\u65f6\u533a\u3002 */
    @Synchronized fun syncTimeZone(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val current = ZoneId.systemDefault().id
        val previous = prefs.getString(KEY_DEVICE_ZONE, null)
        prefs.edit().putString(KEY_DEVICE_ZONE, current).apply()
        if (previous == null || previous == current) return
        engine(context, store(context)).rezone(System.currentTimeMillis(), previous, ZoneId.of(current))
    }

    @Synchronized fun delivered(context: Context, key: String) {
        val store = store(context)
        store.mark(key, TriggerWindowState.Delivered)
        store.retireDeliveredOneShots()
        engine(context, store).rearm(System.currentTimeMillis())
    }

    @Synchronized fun actionFailed(context: Context, key: String, reason: String) {
        val store = store(context)
        if (store.windows().none { it.key == key }) return
        store.mark(key, TriggerWindowState.Failed, reason.take(160))
        engine(context, store).rearm(System.currentTimeMillis())
    }

    /** \u6682\u505c\u671f\u95f4\u5230\u4e86\u4efb\u52a1\u670d\u52a1\u95e8\u53e3\u7684\u65f6\u6bb5(\u6d3e\u53d1\u540e\u3001\u5f00\u8dd1\u524d\u7528\u6237\u6682\u505c\u4e86):\u8bb0\u6210\u300c\u56e0\u6682\u505c\u8df3\u8fc7\u300d,\u6062\u590d\u540e\u4e0d\u8865\u8dd1\u3002 */
    @Synchronized fun skippedPaused(context: Context, key: String) {
        val store = store(context)
        if (store.windows().none { it.key == key }) return
        store.mark(key, TriggerWindowState.Skipped, PauseFlag.REASON)
        engine(context, store).rearm(System.currentTimeMillis())
    }

    @Synchronized fun interrupted(context: Context, key: String, reason: String) {
        val store = store(context)
        if (!store.mark(key, TriggerWindowState.Unknown, reason)) return
        store.windows().firstOrNull { it.key == key }?.let { window ->
            store.get(window.triggerId)?.let { trigger ->
                if (!hasSavedResult(context, key)) runCatching { reportUncertain(context, trigger, key) }
                    .onFailure { Log.w("OrbitTrigger", "could not report interrupted task", it) }
            }
        }
        engine(context, store).rearm(System.currentTimeMillis())
    }

    /** The service can stop after a result is persisted while outcome judging still runs in the app scope. */
    @Synchronized fun recoverAfterServiceStop(context: Context) {
        val store = store(context)
        recoverActive(context, store, "task service stopped before result confirmation")
        rearm(context)
    }

    @Synchronized fun checked(context: Context, key: String, goal: String, threadId: String, outcome: ConditionOutcome) {
        val store = store(context)
        val window = store.windows().firstOrNull { it.key == key && it.state == TriggerWindowState.Dispatched } ?: return
        if (outcome is ConditionOutcome.Error) {
            store.mark(window.key, TriggerWindowState.Failed, outcome.reason)
            return
        }
        outcome as ConditionOutcome.Checked
        // \u68c0\u67e5\u529e\u5b8c\u65f6\u7528\u6237\u5df2\u6682\u505c:\u4e0d\u6267\u884c\u52a8\u4f5c,\u4e5f\u4e0d\u8bb0\u8fd9\u6b21\u68c0\u67e5\u7684\u7ed3\u8bba(\u6062\u590d\u540e\u7684\u4e0b\u4e00\u6b21\u68c0\u67e5\u7167\u5e38\u6bd4\u8f83)
        if (OrbitPause.get(context).paused()) {
            store.mark(window.key, TriggerWindowState.Skipped, PauseFlag.REASON)
            return
        }
        val trigger = store.get(window.triggerId) ?: return
        val decision = trigger.afterCheck(outcome, System.currentTimeMillis(), slotMs = window.dueAtMs)
        store.upsert(decision.next)
        if (!decision.fire) {
            store.mark(window.key, TriggerWindowState.Skipped, decision.reason)
            return
        }
        store.mark(window.key, TriggerWindowState.ActionDispatched)
        try { TaskService.startTrigger(context, goal, threadId, key, null, null) }
        catch (e: Exception) { reportStartFailure(context, store, trigger, window.key, e, before = trigger) }
    }

    @Synchronized fun list(context: Context): List<TriggerDefinition> = store(context).all()

    /** \u8fd9\u4e2a\u8ba1\u5212\u5728 [key] \u8fd9\u4e00\u6b21\u4e4b\u524d\u63a5\u8fde\u5931\u8d25\u4e86\u51e0\u6b21,\u89c1 [com.orbit.assistant.core.trigger.failureStreakBefore]\u3002 */
    @Synchronized fun failureStreakBefore(context: Context, key: String): Int = com.orbit.assistant.core.trigger.failureStreakBefore(store(context).windows(), key)

    fun canScheduleExactly(context: Context): Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
        context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()

    @Synchronized fun snapshot(context: Context): TriggerSnapshot = store(context).let {
        TriggerSnapshot(it.all(), it.windows())
    }

    /** \u6682\u505c\u6216\u6062\u590d;\u6539\u4e0d\u4e86(\u6ca1\u6709\u8fd9\u4e2a\u8ba1\u5212\u3001\u6062\u590d\u8dd1\u8fc7\u7684\u4e00\u6b21\u6027\u8ba1\u5212)\u65f6\u8fd4\u56de false,\u89c1 [TriggerEngine.setEnabled]\u3002 */
    @Synchronized fun setEnabled(context: Context, id: String, enabled: Boolean): Boolean =
        store(context).let { engine(context, it).setEnabled(id, enabled, System.currentTimeMillis()) }

    @Synchronized fun remove(context: Context, id: String) {
        val store = store(context)
        store.remove(id)
        engine(context, store).rearm(System.currentTimeMillis())
    }

    @Synchronized fun reschedule(context: Context, id: String, nextAtMs: Long) {
        val store = store(context)
        store.get(id)?.let { trigger ->
            store.upsert(trigger.rescheduledTo(nextAtMs))
        }
        engine(context, store).rearm(System.currentTimeMillis())
    }

    @Synchronized fun runNow(context: Context, id: String) {
        val store = store(context)
        val trigger = store.get(id) ?: error(tr(R.string.trigger_deleted))
        if (OrbitPause.get(context).paused()) error(tr(R.string.pause_blocked_plan))
        val window = store.claimNow(id, System.currentTimeMillis()) ?: error(tr(R.string.trigger_busy))
        try {
            if (trigger.reminderText != null) deliverReminder(context, store, trigger, window.key)
            else TaskService.startTrigger(context, trigger.goal, trigger.threadId, window.key,
                trigger.conditionCheckGoal(ZoneId.systemDefault()), trigger.conditionGoal)
            store.mark(window.key, TriggerWindowState.Dispatched)
        } catch (e: Exception) {
            reportStartFailure(context, store, trigger, window.key, e)
            throw e
        } finally {
            engine(context, store).rearm(System.currentTimeMillis())
        }
    }

    private fun store(context: Context): FileTriggerStore {
        val store = FileTriggerStore(File(context.filesDir, "triggers-v3.json"))
        if (!recovered) {
            recoverActive(context, store, "process restarted before result was confirmed")
            recovered = true
        }
        return store
    }

    private fun recoverActive(context: Context, store: FileTriggerStore, reason: String) {
        store.windows().filter { it.state in setOf(
            TriggerWindowState.Claimed, TriggerWindowState.Dispatched, TriggerWindowState.ActionDispatched,
        ) }.forEach {
            val trigger = store.get(it.triggerId)
            if (trigger?.reminderText != null) {
                runCatching { deliverReminder(context, store, trigger, it.key) }
                    .onFailure { error -> store.mark(it.key, TriggerWindowState.Unknown, error::class.simpleName) }
            } else {
                store.mark(it.key, TriggerWindowState.Unknown, reason)
                if (trigger != null && !hasSavedResult(context, it.key))
                    runCatching { reportUncertain(context, trigger, it.key) }
                        .onFailure { error -> Log.w("OrbitTrigger", "could not report recovered task", error) }
            }
        }
    }

    private fun engine(context: Context, store: FileTriggerStore) = TriggerEngine(store,
        { at -> arm(context, at) }, isIdle = { !((context.applicationContext as OrbitApp).taskState.busy.value) },
        paused = OrbitPause.get(context)) { trigger, window ->
            if (trigger.reminderText != null) deliverReminder(context, store, trigger, window.key)
            else try { TaskService.startTrigger(context, trigger.goal, trigger.threadId, window.key,
                    trigger.conditionCheckGoal(ZoneId.systemDefault()), trigger.conditionGoal) }
                catch (e: Exception) { reportStartFailure(context, store, trigger, window.key, e); throw e }
        }

    private fun deliverReminder(context: Context, store: FileTriggerStore, trigger: TriggerDefinition, key: String) {
        val text = trigger.reminderText ?: return
        val conversations = ConversationStore.shared(context)
        val runId = "reminder:$key"
        if (conversations.turns(trigger.threadId).none { it.runId == runId }) {
            conversations.append(trigger.threadId, Turn(trigger.goal, text, "succeeded", runId = runId))
        }
        notifyLocal(context, trigger.threadId, key, tr(R.string.trigger_reminder), text)
        store.mark(key, TriggerWindowState.Delivered)
        store.retireDeliveredOneShots()
    }

    private fun reportStartFailure(context: Context, store: FileTriggerStore, trigger: TriggerDefinition,
        key: String, error: Exception, before: TriggerDefinition? = null) {
        val message = tr(R.string.trigger_not_started_body)
        Log.w("OrbitTrigger", "scheduled task could not start", error)
        store.mark(key, TriggerWindowState.Failed, tr(R.string.trigger_start_failed))
        if (before != null) store.get(trigger.id)?.let { store.upsert(it.revertFire(before)) }
        val conversations = ConversationStore.shared(context)
        val runId = "schedule-failed:$key"
        if (conversations.turns(trigger.threadId).none { it.runId == runId }) {
            conversations.append(trigger.threadId, Turn(trigger.goal, message, "failed", runId = runId))
        }
        notifyLocal(context, trigger.threadId, key, tr(R.string.trigger_not_started), message)
    }

    private fun hasSavedResult(context: Context, key: String): Boolean =
        (context.applicationContext as OrbitApp).runStore.all().any {
            it.triggerWindowKey == key && it.reply != null
        }

    private fun reportUncertain(context: Context, trigger: TriggerDefinition, key: String) {
        val message = tr(R.string.trigger_interrupted_body)
        val conversations = ConversationStore.shared(context)
        val runId = "schedule-uncertain:$key"
        if (conversations.turns(trigger.threadId).none { it.runId == runId }) {
            conversations.append(trigger.threadId, Turn(trigger.goal, message, "unverified", runId = runId))
        }
        notifyLocal(context, trigger.threadId, key, tr(R.string.trigger_unconfirmed), message)
    }

    private fun notifyLocal(context: Context, threadId: String, key: String, title: String, text: String) {
        val notifications = context.getSystemService(NotificationManager::class.java)
        TaskService.ensureChannels(context)
        val open = PendingIntent.getActivity(context, key.hashCode(),
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra(MainActivity.EXTRA_OPEN_CONVERSATION, threadId),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        if (notifications.areNotificationsEnabled()) {
            runCatching { notifications.notify(key.hashCode(), Notification.Builder(context, TaskService.CHANNEL_RESULT)
                .setSmallIcon(R.drawable.ic_notification).setContentTitle(title)
                .setContentText(text).setStyle(Notification.BigTextStyle().bigText(text))
                .setContentIntent(open).setAutoCancel(true).applyScheduledQuietHours(context).build()) }
                .onFailure { Log.w("OrbitTrigger", "reminder notification failed", it) }
        }
    }

    private fun arm(context: Context, atMs: Long?) {
        val alarms = context.getSystemService(AlarmManager::class.java)
        val intent = Intent(context, TriggerAlarmReceiver::class.java).setAction(ACTION)
        val pending = PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        alarms.cancel(pending)
        val at = atMs?.takeUnless { FeatureFlags.get(context).quitRequested() }
        if (at != null) {
            if (canScheduleExactly(context)) alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
            else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
        }
    }

    private const val ACTION = "com.orbit.assistant.task.TRIGGER_ALARM"
    private const val PREFS = "triggers"
    private const val PROMPTED = "exact_alarm_prompted"
    private const val KEY_DEVICE_ZONE = "device_timezone"
}

/** \u51c6\u65f6\u95f9\u949f\u6743\u9650\u7684\u5f15\u5bfc:\u6ca1\u5f00\u65f6\u53ea\u4e3b\u52a8\u63d0\u9192\u4e00\u6b21,\u4e4b\u540e\u5728\u5b9a\u65f6\u4efb\u52a1\u9875\u4e00\u76f4\u5199\u660e\u3002 */
object ExactAlarmGuide {
    val TITLE: String get() = tr(R.string.trigger_alarm_title)
    val BODY: String get() = tr(R.string.trigger_alarm_body)

    fun shouldPrompt(granted: Boolean, prompted: Boolean): Boolean = !granted && !prompted
}

/** \u95f9\u949f\u5e7f\u64ad\u7684 goAsync \u671f\u95f4\u7cfb\u7edf\u66ff App \u6491\u7740 CPU;\u6d3e\u53d1\u5230\u4efb\u52a1\u670d\u52a1\u90a3\u4e00\u6bb5\u7531 [TriggerHandoffWake] \u63a5\u7740\u6491\u3002 */
class TriggerAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != "com.orbit.assistant.task.TRIGGER_ALARM") return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try { TriggerRuntime.fire(context.applicationContext) }
            catch (e: Exception) { Log.e("OrbitTrigger", "alarm dispatch failed", e) }
            finally { pending.finish() }
        }
    }
}
