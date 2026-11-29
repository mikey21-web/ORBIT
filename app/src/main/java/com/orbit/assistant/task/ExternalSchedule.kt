package com.orbit.assistant.task

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.util.Log
import com.orbit.assistant.chat.ConversationStore
import com.orbit.assistant.core.trigger.TriggerDefinition
import com.orbit.assistant.core.trigger.TriggerSource
import com.orbit.assistant.settings.FeatureFlags
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * \u5916\u90e8\u811a\u672c\u7ecf\u5e7f\u64ad(com.orbit.assistant.SCHEDULE)\u5efa\u5b9a\u65f6\u4efb\u52a1\u7684\u5165\u53e3\u3002
 * \u5e7f\u64ad\u662f fire-and-forget,\u6ca1\u6709\u8fd4\u56de\u503c:\u62d2\u7edd\u539f\u56e0\u5199\u8fdb logcat,\u7edd\u4e0d\u9759\u9ed8\u6392\u961f\u3002
 */
object ExternalSchedule {
    const val ACTION = "com.orbit.assistant.SCHEDULE"

    /** \u6bcf\u5206\u949f\u6700\u591a\u63a5\u51e0\u6761;\u8d85\u8fc7\u76f4\u63a5\u62d2\u7edd,\u4e0d\u6392\u961f\u3002 */
    private const val LIMIT_PER_MINUTE = 5
    private const val WINDOW_MS = 60_000L
    private const val PREFS = "external_schedule"
    private const val KEY_RECENT = "recent_accepted_ms"
    private const val MAX_PROMPT = 4000

    enum class Outcome { Disabled, RateLimited, MissingPrompt, PromptTooLong, InvalidTime, TimeNotFuture, Scheduled }

    @Synchronized
    fun accept(context: Context, prompt: String?, at: String?): Outcome {
        val app = context.applicationContext
        if (!FeatureFlags.get(app).externalSchedule()) {
            Log.w("OrbitExternal", "external schedule rejected: disabled")
            return Outcome.Disabled
        }
        val goal = prompt?.trim().orEmpty()
        if (goal.isEmpty()) {
            Log.w("OrbitExternal", "external schedule rejected: missing prompt")
            return Outcome.MissingPrompt
        }
        if (goal.length > MAX_PROMPT) {
            Log.w("OrbitExternal", "external schedule rejected: prompt too long")
            return Outcome.PromptTooLong
        }
        val atMs = when {
            at == null -> System.currentTimeMillis()
            else -> {
                val parsed = runCatching { Instant.parse(at.trim()).toEpochMilli() }.getOrNull()
                if (parsed == null) {
                    Log.w("OrbitExternal", "external schedule rejected: invalid time")
                    return Outcome.InvalidTime
                }
                if (parsed <= System.currentTimeMillis()) {
                    Log.w("OrbitExternal", "external schedule rejected: time not future")
                    return Outcome.TimeNotFuture
                }
                parsed
            }
        }
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!allowNow(prefs)) {
            Log.w("OrbitExternal", "external schedule rejected: rate limited")
            return Outcome.RateLimited
        }
        val threadId = ConversationStore.shared(app).newConversation()
        val plan = TriggerDefinition(UUID.randomUUID().toString(), threadId, goal, atMs, source = TriggerSource.External)
        TriggerRuntime.schedule(app, plan)
        Log.i("OrbitExternal", "external schedule accepted: id=${plan.id} at=$atMs")
        return Outcome.Scheduled
    }

    /** \u8bb0\u4e0b\u6700\u8fd1\u4e00\u5206\u949f\u5185\u771f\u6b63\u63a5\u4e0b\u7684\u4efb\u52a1;\u7a97\u53e3\u5185\u6ee1 [LIMIT_PER_MINUTE] \u6761\u5373\u62d2\u7edd\u3002 */
    private fun allowNow(prefs: SharedPreferences): Boolean {
        val now = System.currentTimeMillis()
        val recent = prefs.getString(KEY_RECENT, "").orEmpty()
            .split(',').mapNotNull { it.toLongOrNull() }
            .filter { now - it < WINDOW_MS }
        if (recent.size >= LIMIT_PER_MINUTE) return false
        prefs.edit().putString(KEY_RECENT, (recent + now).joinToString(",")).apply()
        return true
    }
}

/** \u63a5\u5916\u90e8\u811a\u672c\u7684\u5e7f\u64ad:prompt \u5fc5\u586b,at \u53ef\u9009(ISO 8601 \u5e26\u65f6\u533a,\u7f3a\u7701\u7acb\u5373\u6267\u884c)\u3002 */
class ExternalScheduleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ExternalSchedule.ACTION) return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                ExternalSchedule.accept(context, intent.getStringExtra("prompt"), intent.getStringExtra("at"))
            } catch (e: Exception) {
                Log.e("OrbitExternal", "external schedule failed", e)
            } finally {
                pending.finish()
            }
        }
    }
}
