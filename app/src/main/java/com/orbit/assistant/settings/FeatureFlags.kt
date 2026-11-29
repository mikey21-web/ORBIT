package com.orbit.assistant.settings

import android.content.Context
import android.content.SharedPreferences
import com.orbit.assistant.capsule.CapsuleCardScale
import com.orbit.assistant.capsule.CapsuleDock
import com.orbit.assistant.capsule.CardDocking
import com.orbit.assistant.capsule.CapsuleIdleOpacity
import com.orbit.assistant.capsule.CapsuleMode
import com.orbit.assistant.capsule.DockSide
import com.orbit.assistant.core.agent.SpeedFlags
import com.orbit.assistant.core.cap.phone.OperatingPace
import com.orbit.assistant.core.learn.knowledge.GuideCatalog
import com.orbit.assistant.chat.AutoArchive
import com.orbit.assistant.core.model.usage.ProactiveBudget
import com.orbit.assistant.core.model.usage.TokenBudgetLimits
import com.orbit.assistant.task.ParallelCapability
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import java.time.LocalTime

/** \u529f\u80fd\u5f00\u5173\u3002\u63d0\u901f\u5f00\u5173\u5b58\u6210 [SpeedFlags.describe] \u7684\u683c\u5f0f,\u8bc4\u6d4b\u8dd1\u5668\u53ef\u7528\u53c2\u6570\u8986\u76d6\u3002 */
class FeatureFlags(private val prefs: SharedPreferences) {
    fun scheduledQuietHours(): ScheduledQuietHours {
        val parts = prefs.getString(SCHEDULED_QUIET_HOURS, null)?.split(',')
        if (parts?.size != 3) return ScheduledQuietHours.DEFAULT
        return runCatching {
            ScheduledQuietHours(parts[0].toBooleanStrict(), LocalTime.parse(parts[1]), LocalTime.parse(parts[2]))
        }.getOrDefault(ScheduledQuietHours.DEFAULT)
    }

    fun setScheduledQuietHours(hours: ScheduledQuietHours) {
        prefs.edit().putString(SCHEDULED_QUIET_HOURS, "${hours.enabled},${hours.start},${hours.end}").apply()
    }

    fun personalStart(): Boolean = prefs.getBoolean(PERSONAL_START, false)

    fun setPersonalStart(on: Boolean) {
        prefs.edit().putBoolean(PERSONAL_START, on).apply()
    }

    /** \u8fd8\u6ca1\u505a\u8fc7\u7684\u9ed8\u8ba4\u503c\u5347\u7ea7(\u89c1 [SPEED_UPGRADES])\u5404\u505a\u4e00\u6b21;\u5347\u7ea7\u4e4b\u540e\u7528\u6237\u624b\u52a8\u5173\u6389\u5c31\u4fdd\u6301\u5173\u95ed\u3002 */
    fun speedFlags(): SpeedFlags {
        val flags = prefs.getString(SPEED_FLAGS, null)?.let { runCatching { SpeedFlags.parse(it) }.getOrNull() } ?: SpeedFlags.OFF
        val pending = SPEED_UPGRADES.filter { (key, _) -> !prefs.getBoolean(key, false) }
        if (pending.isEmpty()) return flags
        val upgraded = pending.fold(flags) { f, (_, upgrade) -> upgrade(f) }
        setSpeed(upgraded)
        return upgraded
    }

    fun setSpeed(flags: SpeedFlags) {
        val edit = prefs.edit().putString(SPEED_FLAGS, flags.describe())
        SPEED_UPGRADES.forEach { (key, _) -> edit.putBoolean(key, true) }
        edit.commit()
    }

    /** \u5e76\u884c\u4efb\u52a1\u65f6\u6700\u591a\u540c\u65f6\u8dd1\u51e0\u4e2a(\u7528\u6237\u8bbe\u5b9a,1–3);\u771f\u6b63\u7684\u4e0a\u9650\u8fd8\u8981\u770b\u8bbe\u5907,\u89c1 ParallelCapability\u3002 */
    fun parallelMax(): Int = prefs.getInt(PARALLEL_MAX, ParallelCapability.DEFAULT_MAX)

    fun setParallelMax(max: Int) {
        prefs.edit().putInt(PARALLEL_MAX, max).commit()
    }

    /** \u6bcf\u4e2a\u4efb\u52a1\u6700\u591a\u8d70\u591a\u5c11\u6b65;null \u8868\u793a\u4e0d\u9650\u5236\u3002\u9ed8\u8ba4\u4e0d\u9650\u5236,\u4e0b\u6b21\u4efb\u52a1\u8d77\u751f\u6548\u3002 */
    fun taskStepLimit(): Int? = prefs.getInt(TASK_STEP_LIMIT, 0).takeIf { it in 1..MAX_TASK_STEP_LIMIT }

    fun setTaskStepLimit(limit: Int?) {
        prefs.edit().putInt(TASK_STEP_LIMIT, (limit ?: 0).coerceIn(0, MAX_TASK_STEP_LIMIT)).commit()
    }

    /**
     * \u5b9a\u65f6\u4efb\u52a1\u4e00\u6b21\u6700\u591a\u8dd1\u591a\u5c11\u5206\u949f(\u65e0\u4eba\u5728\u573a,\u5361\u4f4f\u4e86\u6ca1\u4eba\u505c);null \u8868\u793a\u4e0d\u9650\u5236\u3002\u9ed8\u8ba4\u4e0d\u9650\u5236,\u548c\u6b65\u6570\u4e0a\u9650\u4e00\u6837,\u4e0b\u6b21\u89e6\u53d1\u8d77\u751f\u6548\u3002
     * \u53ea\u8ba4 [TRIGGER_RUN_MINUTES] \u91cc\u7684\u51e0\u6863,\u5b58\u4e86\u522b\u7684\u503c\u6309\u4e0d\u9650\u5236\u7b97\u3002
     */
    fun triggerRunMinutes(): Int? = prefs.getInt(TRIGGER_RUN_LIMIT, 0).takeIf { it in TRIGGER_RUN_MINUTES }

    fun setTriggerRunMinutes(minutes: Int?) {
        prefs.edit().putInt(TRIGGER_RUN_LIMIT, minutes?.takeIf { it in TRIGGER_RUN_MINUTES } ?: 0).commit()
    }

    /**
     * \u4e00\u4e2a\u4efb\u52a1\u91cc\u6c99\u7bb1\u547d\u4ee4\u7d2f\u8ba1\u6700\u591a\u8dd1\u591a\u5c11\u5206\u949f(\u88c5\u4f9d\u8d56\u3001\u7f16\u8bd1\u8fd9\u7c7b\u6d3b\u5bb9\u6613\u8d85);\u53ea\u8ba4 [SANDBOX_BUDGET_MINUTES] \u91cc\u7684\u51e0\u6863,
     * \u6ca1\u8bbe\u6216\u5b58\u4e86\u522b\u7684\u503c\u6309\u9ed8\u8ba4(\u4e0e [SANDBOX_BUDGET_MS] \u4e00\u81f4)\u7b97,\u4e0b\u4e00\u4e2a\u4efb\u52a1\u8d77\u751f\u6548\u3002
     */
    fun sandboxBudgetMinutes(): Int =
        prefs.getInt(SANDBOX_BUDGET_LIMIT, 0).takeIf { it in SANDBOX_BUDGET_MINUTES } ?: DEFAULT_SANDBOX_BUDGET_MINUTES

    fun setSandboxBudgetMinutes(minutes: Int) {
        prefs.edit().putInt(SANDBOX_BUDGET_LIMIT, minutes.takeIf { it in SANDBOX_BUDGET_MINUTES } ?: 0).commit()
    }

    /**
     * \u5355\u4e2a\u4e0a\u4f20\u6587\u4ef6(\u804a\u5929\u9644\u4ef6\u3001\u5fae\u4fe1\u56fe\u7247\u3001\u7535\u8111\u53d1\u4efb\u52a1\u5e26\u7684\u6587\u4ef6)\u6700\u5927\u591a\u5c11 MB;\u53ea\u8ba4 [ATTACHMENT_FILE_LIMIT_MB] \u91cc\u7684\u51e0\u6863,
     * \u6ca1\u8bbe\u6216\u5b58\u4e86\u522b\u7684\u503c\u6309\u9ed8\u8ba4(\u4e0e Attachments.MAX_BYTES \u4e00\u81f4)\u7b97,\u6539\u5b8c\u4e0b\u4e00\u6b21\u5bfc\u5165\u751f\u6548\u3002
     */
    fun attachmentMaxMb(): Int =
        prefs.getInt(ATTACHMENT_FILE_LIMIT, 0).takeIf { it in ATTACHMENT_FILE_LIMIT_MB } ?: DEFAULT_ATTACHMENT_FILE_LIMIT_MB

    fun attachmentMaxBytes(): Long = attachmentMaxMb().toLong() shl 20

    fun setAttachmentMaxMb(mb: Int) {
        prefs.edit().putInt(ATTACHMENT_FILE_LIMIT, mb.takeIf { it in ATTACHMENT_FILE_LIMIT_MB } ?: 0).commit()
    }

    /**
     * \u4e00\u4e2a\u5de5\u4f5c\u533a(\u5bf9\u8bdd\u6c99\u7bb1\u76ee\u5f55)\u6700\u591a\u5360\u591a\u5c11 GB;\u53ea\u8ba4 [WORKSPACE_LIMIT_GB] \u91cc\u7684\u51e0\u6863,
     * \u6ca1\u8bbe\u6216\u5b58\u4e86\u522b\u7684\u503c\u6309\u9ed8\u8ba4(\u4e0e Attachments.WORKSPACE_MAX \u4e00\u81f4)\u7b97\u3002
     */
    fun workspaceMaxGb(): Int =
        prefs.getInt(WORKSPACE_LIMIT, 0).takeIf { it in WORKSPACE_LIMIT_GB } ?: DEFAULT_WORKSPACE_LIMIT_GB

    fun workspaceMaxBytes(): Long = workspaceMaxGb().toLong() shl 30

    /** \u804a\u5929\u9644\u4ef6\u4e0e\u8bbe\u5907\u6587\u4ef6\u5bfc\u5165\u5171\u7528\u7684\u4f53\u79ef\u6863\u4f4d,\u6bcf\u6b21\u53d6\u7528\u90fd\u662f\u5f53\u524d\u8bbe\u7f6e\u3002 */
    fun attachmentLimits() = com.orbit.assistant.cap.sandbox.AttachmentLimits(attachmentMaxBytes(), workspaceMaxBytes())

    fun setWorkspaceMaxGb(gb: Int) {
        prefs.edit().putInt(WORKSPACE_LIMIT, gb.takeIf { it in WORKSPACE_LIMIT_GB } ?: 0).commit()
    }

    /** \u6bcf\u4e2a\u4efb\u52a1\u5141\u8bb8\u5df2\u62a5\u544a\u7684\u8f93\u5165\u52a0\u8f93\u51fa Token \u603b\u91cf;null \u8868\u793a\u4e0d\u9650\u5236,\u4e0b\u6b21\u4efb\u52a1\u8d77\u751f\u6548\u3002 */
    fun taskTokenBudget(): Long? = prefs.getLong(TASK_TOKEN_BUDGET, 0L).takeIf(TokenBudgetLimits::valid)

    fun setTaskTokenBudget(limit: Long?) {
        prefs.edit().putLong(TASK_TOKEN_BUDGET, limit?.takeIf(TokenBudgetLimits::valid) ?: 0L).commit()
    }

    /** \u4e3b\u52a8\u80fd\u529b\u6bcf\u5929(\u672c\u5730\u65e5\u5386\u65e5,\u5404\u670d\u52a1\u5546\u5408\u8ba1)\u5141\u8bb8\u5df2\u62a5\u544a\u7684 Token;\u6ca1\u8bbe\u6216\u4e0d\u5408\u6cd5\u65f6\u6309\u9ed8\u8ba4\u503c,\u6ca1\u6709\u300c\u4e0d\u9650\u5236\u300d\u3002 */
    fun proactiveDailyTokenBudget(): Long =
        ProactiveBudget.limitOf(prefs.getLong(PROACTIVE_DAILY_TOKEN_BUDGET, 0L))

    /** \u4e0d\u5728 [TokenBudgetLimits] \u8303\u56f4\u5185\u7684\u503c(\u542b null)\u5b58\u6210\u300c\u6ca1\u8bbe\u300d,\u8bfb\u51fa\u6765\u5c31\u662f\u9ed8\u8ba4\u503c\u3002 */
    fun setProactiveDailyTokenBudget(limit: Long?) {
        prefs.edit().putLong(PROACTIVE_DAILY_TOKEN_BUDGET, limit?.takeIf(TokenBudgetLimits::valid) ?: 0L).commit()
    }

    /** \u5e72\u6d3b\u65f6\u5c4f\u5e55\u4fdd\u6301\u5e38\u4eae;\u9ed8\u8ba4\u5f00,\u7528\u6237\u53ef\u4ee5\u5173\u3002 */
    fun keepScreenOn(): Boolean = prefs.getBoolean(KEEP_SCREEN_ON, true)

    fun setKeepScreenOn(on: Boolean) {
        prefs.edit().putBoolean(KEEP_SCREEN_ON, on).commit()
    }

    /** Hide this activity in Recents; changing it is synchronized with the system by RecentsExclusion. */
    fun excludeFromRecents(): Boolean = prefs.getBoolean(EXCLUDE_FROM_RECENTS, false)

    fun setExcludeFromRecents(on: Boolean): Boolean = prefs.edit().putBoolean(EXCLUDE_FROM_RECENTS, on).commit()

    fun wakeWord(): Boolean = prefs.getBoolean(WAKE_WORD, false)

    fun setWakeWord(on: Boolean) {
        prefs.edit().putBoolean(WAKE_WORD, on).commit()
    }

    fun tokenSaver(): Boolean = prefs.getBoolean(TOKEN_SAVER, false)

    fun setTokenSaver(on: Boolean) {
        prefs.edit().putBoolean(TOKEN_SAVER, on).commit()
    }

    fun showTaskCost(): Boolean = prefs.getBoolean(SHOW_TASK_COST, false)

    fun setShowTaskCost(on: Boolean) {
        prefs.edit().putBoolean(SHOW_TASK_COST, on).apply()
    }

    fun showTaskCostChanges(): Flow<Boolean> = callbackFlow {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == null || key == SHOW_TASK_COST) trySend(showTaskCost())
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        send(showTaskCost())
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }.distinctUntilChanged()

    /** \u5e72\u6d3b\u65f6\u628a\u88ab\u64cd\u4f5c\u7684 App \u9759\u97f3;\u9ed8\u8ba4\u5f00,\u7528\u6237\u53ef\u4ee5\u5173\u3002 */
    fun muteTarget(): Boolean = prefs.getBoolean(MUTE_TARGET, true)

    fun setMuteTarget(on: Boolean) {
        prefs.edit().putBoolean(MUTE_TARGET, on).commit()
    }

    /** \u5728 App \u91cc\u64cd\u4f5c\u7684\u8282\u594f:\u5feb\u3001\u6807\u51c6(\u9ed8\u8ba4)\u3001\u50cf\u4eba(\u89c1 [OperatingPace])\u3002 */
    fun operatingPace(): OperatingPace = OperatingPace.parse(prefs.getString(OPERATING_PACE, null)) ?: OperatingPace.DEFAULT

    fun setOperatingPace(pace: OperatingPace) {
        prefs.edit().putString(OPERATING_PACE, pace.name).commit()
    }

    /**
     * \u6309\u5e94\u7528\u7684\u64cd\u4f5c\u8282\u594f\u8986\u76d6(\u5305\u540d → \u6863\u4f4d)\u3002\u5217\u8868\u8fd8\u6ca1\u521d\u59cb\u5316\u8fc7\u65f6\u5148\u628a\u5185\u7f6e App \u77e5\u8bc6\u6807 careful \u7684 App \u9884\u7f6e\u4e3a\u300c\u50cf\u4eba\u300d
     * (\u89c1 [GuideCatalog.carefulApps]);\u4e4b\u540e\u8fd0\u884c\u65f6\u53ea\u770b\u8fd9\u4efd\u5217\u8868,App \u77e5\u8bc6\u7684 pace \u4e0d\u518d\u53c2\u4e0e\u3002
     * \u89e3\u6790\u5931\u8d25\u6309\u6ca1\u521d\u59cb\u5316\u5904\u7406(\u4e0b\u6b21\u8bfb\u53d6\u91cd\u65b0\u9884\u7f6e)\u3002
     */
    fun appPaceOverrides(): Map<String, OperatingPace> {
        val stored = prefs.getString(APP_PACE_OVERRIDES, null)
        if (stored != null) {
            val parsed = runCatching { parseAppPaceOverrides(stored) }.getOrNull()
            if (parsed != null) return parsed
        }
        val seeded = GuideCatalog.loadBundled().carefulApps().associateWith { OperatingPace.HUMAN }
        setAppPaceOverrides(seeded)
        return seeded
    }

    /** \u6574\u8868\u5199\u56de(\u8bbe\u7f6e\u9875\u589e\u5220\u6539\u540e\u8c03\u7528);\u7a7a\u8868\u4e5f\u843d\u76d8(\u7528\u6237\u5220\u5149 = \u660e\u786e\u4e0d\u518d\u6309\u5e94\u7528\u533a\u5206,\u522b\u518d\u91cd\u65b0\u9884\u7f6e)\u3002 */
    fun setAppPaceOverrides(overrides: Map<String, OperatingPace>) {
        val json = overrides.toSortedMap().entries.joinToString(prefix = "{", postfix = "}") { (pkg, pace) ->
            "\"${pkg.replace("\\", "\\\\").replace("\"", "\\\"")}\":\"${pace.name}\""
        }
        prefs.edit().putString(APP_PACE_OVERRIDES, json).commit()
    }

    private fun parseAppPaceOverrides(json: String): Map<String, OperatingPace> =
        kotlinx.serialization.json.Json.parseToJsonElement(json).let { o ->
            buildMap {
                for ((k, v) in (o as kotlinx.serialization.json.JsonObject)) {
                    OperatingPace.parse((v as kotlinx.serialization.json.JsonPrimitive).content)?.let { pace -> put(k, pace) }
                }
            }
        }

    /** \u754c\u9762\u914d\u8272:\u8ddf\u968f\u7cfb\u7edf\u3001\u4e00\u76f4\u6d45\u8272\u3001\u4e00\u76f4\u6df1\u8272(\u89c1 [ThemeMode])\u3002\u754c\u9762\u8ddf\u7740 [themeModeChanges] \u5f53\u573a\u6362,\u4e0d\u7528\u91cd\u5efa\u3002 */
    fun themeMode(): ThemeMode = ThemeMode.parse(prefs.getString(THEME_MODE, null))

    /** \u5916\u89c2\u7684\u5f53\u524d\u503c,\u4e4b\u540e\u6bcf\u6b21\u6539\u52a8\u518d\u53d1\u4e00\u6b21(\u8bbe\u7f6e\u9875\u6539\u7684\u3001\u4efb\u52a1\u91cc\u6539\u7684\u90fd\u4e00\u6837)\u3002 */
    fun themeModeChanges(): Flow<ThemeMode> = callbackFlow {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == null || key == THEME_MODE) trySend(themeMode())
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        send(themeMode())
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }.distinctUntilChanged()

    fun setThemeMode(mode: ThemeMode) {
        prefs.edit().putString(THEME_MODE, mode.name).commit()
    }

    /** \u5f3a\u8c03\u8272(\u89c1 [ThemeAccent]),\u9ed8\u8ba4\u84dd\u8272\u3002\u548c\u5916\u89c2\u4e00\u6837\u8ddf\u7740 [themeAccentChanges] \u5f53\u573a\u6362,\u4e0d\u7528\u91cd\u5efa\u3002 */
    fun themeAccent(): ThemeAccent = ThemeAccent.parse(prefs.getString(THEME_ACCENT, null))

    /** \u5f3a\u8c03\u8272\u7684\u5f53\u524d\u503c,\u4e4b\u540e\u6bcf\u6b21\u6539\u52a8\u518d\u53d1\u4e00\u6b21\u3002 */
    fun themeAccentChanges(): Flow<ThemeAccent> = callbackFlow {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == null || key == THEME_ACCENT) trySend(themeAccent())
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        send(themeAccent())
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }.distinctUntilChanged()

    fun setThemeAccent(accent: ThemeAccent) {
        prefs.edit().putString(THEME_ACCENT, accent.name).commit()
    }

    /** \u80cc\u666f\u56fe\u7247\u600e\u4e48\u663e\u793a(\u89c1 [SkinSpec]);\u5b58\u7684\u503c\u8d85\u51fa\u8303\u56f4\u65f6\u62c9\u56de\u8303\u56f4\u5185\u3002\u8ddf\u7740 [skinChanges] \u5f53\u573a\u6362,\u4e0d\u7528\u91cd\u5efa\u3002 */
    fun skin(): SkinSpec = SkinSpec(
        version = prefs.getLong(SKIN_VERSION, 0L),
        scrim = prefs.getInt(SKIN_SCRIM, SkinSpec.DEFAULT_SCRIM).coerceIn(SkinSpec.MIN_SCRIM, SkinSpec.MAX_SCRIM),
        blur = SkinBlur.parse(prefs.getString(SKIN_BLUR, null)),
        focus = prefs.getFloat(SKIN_FOCUS, 0f).coerceIn(-1f, 1f),
        accentFromImage = prefs.getBoolean(SKIN_ACCENT_FOLLOW, true),
        hue = if (prefs.contains(SKIN_HUE)) prefs.getFloat(SKIN_HUE, 0f) else null,
    )

    fun skinChanges(): Flow<SkinSpec> = callbackFlow {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == null || key in SKIN_KEYS) trySend(skin())
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        send(skin())
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }.distinctUntilChanged()

    fun setSkin(spec: SkinSpec) {
        prefs.edit()
            .putLong(SKIN_VERSION, spec.version)
            .putInt(SKIN_SCRIM, spec.scrim.coerceIn(SkinSpec.MIN_SCRIM, SkinSpec.MAX_SCRIM))
            .putString(SKIN_BLUR, spec.blur.name)
            .putFloat(SKIN_FOCUS, spec.focus.coerceIn(-1f, 1f))
            .putBoolean(SKIN_ACCENT_FOLLOW, spec.accentFromImage)
            .also { e -> if (spec.hue == null) e.remove(SKIN_HUE) else e.putFloat(SKIN_HUE, spec.hue) }
            .commit()
    }

    /**
     * \u5141\u8bb8 Orbit \u6539\u81ea\u5df1\u7684\u8bbe\u7f6e(\u89c1 core \u7684 SelfConfig):\u6a21\u578b\u4e0e Key\u3001\u5220\u6570\u636e\u4e0d\u5728\u5141\u8bb8\u4e4b\u5217\u3002
     * \u9ed8\u8ba4\u5173;\u5f00\u7740\u7684\u65f6\u5019\u4efb\u52a1\u91cc\u624d\u6709 settings_list\u3001settings_set \u8fd9\u4e24\u4ef6\u5de5\u5177\u3002
     */
    fun selfConfig(): Boolean = prefs.getBoolean(SELF_CONFIG, false)

    fun setSelfConfig(on: Boolean) {
        prefs.edit().putBoolean(SELF_CONFIG, on).commit()
    }

    /**
     * \u5141\u8bb8 Orbit \u64cd\u4f5c\u81ea\u5df1\u7684\u754c\u9762(\u89c1 core \u7684 SelfPort):\u6253\u5f00 Orbit \u7684\u9875\u3001\u628a\u5de5\u4f5c\u533a\u6587\u4ef6\u7528 App \u5185\u67e5\u770b\u5668\u6253\u5f00\u3001
     * \u53d1\u901a\u77e5\u3001\u5199\u526a\u8d34\u677f\u3002\u9ed8\u8ba4\u5173;\u6a21\u578b\u6539\u4e0d\u4e86\u8fd9\u4e2a\u5f00\u5173\u3002
     */
    fun selfOperate(): Boolean = prefs.getBoolean(SELF_OPERATE, false)

    fun setSelfOperate(on: Boolean) {
        prefs.edit().putBoolean(SELF_OPERATE, on).commit()
    }

    /**
     * \u5141\u8bb8\u7528\u6237\u5728\u5bf9\u8bdd\u91cc\u7684\u865a\u62df\u5c4f\u5c0f\u7a97\u76f4\u63a5\u64cd\u4f5c(\u70b9 / \u6ed1 / \u8fd4\u56de),\u4e0d\u7528\u628a App \u6574\u4e2a\u632a\u5230\u4e3b\u5c4f\u3002
     * \u9ed8\u8ba4\u5173:\u5f00\u7740\u65f6\u5c0f\u7a97\u5c55\u5f00\u540e\u70b9\u753b\u9762\u4f1a\u771f\u5b9e\u6ce8\u5165\u5230\u865a\u62df\u5c4f,\u624b\u6ed1\u4e00\u4e0b\u53ef\u80fd\u70b9\u6b6a AI \u6b63\u5728\u8dd1\u7684\u4efb\u52a1\u3002
     */
    fun pipOperate(): Boolean = prefs.getBoolean(PIP_OPERATE, false)

    fun setPipOperate(on: Boolean) {
        prefs.edit().putBoolean(PIP_OPERATE, on).commit()
    }

    /**
     * \u5141\u8bb8\u5916\u90e8\u811a\u672c\u7ecf\u5e7f\u64ad(com.orbit.assistant.SCHEDULE)\u5efa\u5b9a\u65f6\u4efb\u52a1;\u9ed8\u8ba4\u5173\u3002
     * \u5f00\u7740\u65f6\u4ecd\u53d7\u9650\u6d41(\u6bcf\u5206\u949f\u51e0\u6761)\u5e76\u6807\u8bb0\u6765\u6e90\u4e3a\u300c\u5916\u90e8\u811a\u672c\u300d,\u51fa\u4e8b\u80fd\u8ffd\u6eaf\u3002
     */
    fun externalSchedule(): Boolean = prefs.getBoolean(EXTERNAL_SCHEDULE, false)

    fun setExternalSchedule(on: Boolean) {
        prefs.edit().putBoolean(EXTERNAL_SCHEDULE, on).commit()
    }

    /** \u8bbe\u5907\u6587\u4ef6\u5bfc\u5165\u662f\u5b9e\u9a8c\u529f\u80fd,\u9ed8\u8ba4\u5173\u95ed,\u4e0b\u6b21\u4efb\u52a1\u751f\u6548\u3002 */
    fun deviceFiles(): Boolean = prefs.getBoolean(DEVICE_FILES, false)

    fun setDeviceFiles(on: Boolean) {
        prefs.edit().putBoolean(DEVICE_FILES, on).commit()
    }

    /** \u81ea\u52a8\u5f52\u6863:\u591a\u4e45\u6ca1\u6709\u65b0\u6d88\u606f\u7684\u5bf9\u8bdd\u81ea\u52a8\u5f52\u6863;0 \u8868\u793a\u5173\u95ed(\u9ed8\u8ba4)\u3002 */
    fun autoArchiveDays(): Int = prefs.getInt(AUTO_ARCHIVE_DAYS, 0).takeIf { it in AutoArchive.DAYS } ?: 0

    fun setAutoArchiveDays(days: Int) {
        prefs.edit().putInt(AUTO_ARCHIVE_DAYS, days.takeIf { it in AutoArchive.DAYS } ?: 0).commit()
    }

    /** \u4e3b\u52a8\u80fd\u529b(\u89c1 [com.orbit.assistant.proactive.ProactiveRuntime]):\u8bfb\u6240\u9009 App \u7684\u901a\u77e5;\u9ed8\u8ba4\u5173\u3002 */
    fun proactive(): Boolean = prefs.getBoolean(PROACTIVE, false)

    fun setProactive(on: Boolean) {
        prefs.edit().putBoolean(PROACTIVE, on).commit()
    }

    /** \u4e3b\u52a8\u80fd\u529b\u5f00\u5173\u7684\u5f53\u524d\u503c,\u4e4b\u540e\u6bcf\u6b21\u6539\u52a8\u518d\u53d1\u4e00\u6b21(\u80f6\u56ca\u636e\u6b64\u624d\u53bb\u53d6\u300c\u503c\u5f97\u63d0\u9192\u300d\u7684\u6761\u6570,\u5173\u7740\u65f6\u4e0d\u5efa\u4e3b\u52a8\u80fd\u529b)\u3002 */
    fun proactiveChanges(): Flow<Boolean> = callbackFlow {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == null || key == PROACTIVE) trySend(proactive())
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        send(proactive())
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }.distinctUntilChanged()

    /** \u4eba\u683c:\u9ed8\u8ba4\u5f00\u3002\u5f00\u5173\u7559\u7740,\u51fa\u95ee\u9898\u65f6\u80fd\u6574\u4f53\u5173\u6389(\u5173\u6389\u540e\u754c\u9762\u4e0d\u663e\u793a\u5165\u53e3,\u4efb\u52a1\u4e5f\u4e0d\u8bfb\u5bf9\u8bdd\u4e0a\u7684\u7ed1\u5b9a)\u3002 */
    fun persona(): Boolean = prefs.getBoolean(PERSONA, true)

    fun setPersona(on: Boolean) {
        prefs.edit().putBoolean(PERSONA, on).commit()
    }
    /** \u60ac\u6d6e\u80f6\u56ca:\u5173\u95ed\u3001\u6709\u4efb\u52a1\u65f6\u663e\u793a(\u9ed8\u8ba4)\u3001\u4e00\u76f4\u663e\u793a\u3002 */
    fun capsuleMode(): CapsuleMode = CapsuleMode.parse(prefs.getString(CAPSULE_MODE, null))

    fun setCapsuleMode(mode: CapsuleMode) {
        val previous = capsuleMode()
        val edit = prefs.edit().putString(CAPSULE_MODE, mode.name)
        val resume = if (mode != CapsuleMode.Off) mode else previous
        if (resume != CapsuleMode.Off) edit.putString(CAPSULE_RESUME_MODE, resume.name)
        edit.commit()
    }

    /** Quick Settings restores the user's previous non-off mode. */
    fun toggleCapsule() {
        val saved = CapsuleMode.parse(prefs.getString(CAPSULE_RESUME_MODE, null))
        setCapsuleMode(if (capsuleMode() == CapsuleMode.Off) saved.takeIf { it != CapsuleMode.Off } ?: CapsuleMode.Always else CapsuleMode.Off)
    }

    fun capsuleHideAtEdge(): Boolean = prefs.getBoolean(CAPSULE_HIDE_AT_EDGE, false)
    fun setCapsuleHideAtEdge(on: Boolean) { prefs.edit().putBoolean(CAPSULE_HIDE_AT_EDGE, on).commit() }
    fun capsuleHideAtEdgeChanges(): Flow<Boolean> = booleanChanges(CAPSULE_HIDE_AT_EDGE, ::capsuleHideAtEdge)

    fun capsuleHideFullscreen(): Boolean = prefs.getBoolean(CAPSULE_HIDE_FULLSCREEN, false)
    fun setCapsuleHideFullscreen(on: Boolean) { prefs.edit().putBoolean(CAPSULE_HIDE_FULLSCREEN, on).commit() }
    fun capsuleHideFullscreenChanges(): Flow<Boolean> = booleanChanges(CAPSULE_HIDE_FULLSCREEN, ::capsuleHideFullscreen)

    private fun booleanChanges(prefKey: String, value: () -> Boolean): Flow<Boolean> = callbackFlow {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, changedKey ->
            if (changedKey == null || changedKey == prefKey) trySend(value())
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        send(value())
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }.distinctUntilChanged()

    /** \u80f6\u56ca\u5f00\u5173\u7684\u5f53\u524d\u503c,\u4e4b\u540e\u6bcf\u6b21\u6539\u52a8\u518d\u53d1\u4e00\u6b21\u3002 */
    fun capsuleModeChanges(): Flow<CapsuleMode> = callbackFlow {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            // \u6e05\u7a7a\u5168\u90e8\u8bbe\u7f6e\u65f6 key \u4e3a null
            if (key == null || key == CAPSULE_MODE) trySend(capsuleMode())
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        send(capsuleMode())
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }.distinctUntilChanged()

    /** \u80f6\u56ca\u9759\u7f6e\u540e\u7684\u4e0d\u900f\u660e\u5ea6;\u53ea\u8ba4 20/40/70/100,\u9ed8\u8ba4 40\u3002 */
    fun capsuleIdleOpacity(): CapsuleIdleOpacity = CapsuleIdleOpacity.parse(prefs.getInt(CAPSULE_IDLE_OPACITY, CapsuleIdleOpacity.DEFAULT.percent))

    fun setCapsuleIdleOpacity(opacity: CapsuleIdleOpacity) {
        prefs.edit().putInt(CAPSULE_IDLE_OPACITY, opacity.percent).commit()
    }

    fun capsuleIdleOpacityChanges(): Flow<CapsuleIdleOpacity> = callbackFlow {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == null || key == CAPSULE_IDLE_OPACITY) trySend(capsuleIdleOpacity())
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        send(capsuleIdleOpacity())
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }.distinctUntilChanged()

    /** \u5c55\u5f00\u7684\u80f6\u56ca\u5361\u7247\u6574\u4f53\u7f29\u653e\u7684\u6863\u4f4d;\u53ea\u8ba4 85/100/115/130,\u9ed8\u8ba4 100(\u6807\u51c6)\u3002 */
    fun capsuleCardScale(): CapsuleCardScale = CapsuleCardScale.parse(prefs.getInt(CAPSULE_CARD_SCALE, CapsuleCardScale.DEFAULT.percent))

    fun setCapsuleCardScale(scale: CapsuleCardScale) {
        prefs.edit().putInt(CAPSULE_CARD_SCALE, scale.percent).commit()
    }

    fun capsuleCardScaleChanges(): Flow<CapsuleCardScale> = callbackFlow {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == null || key == CAPSULE_CARD_SCALE) trySend(capsuleCardScale())
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        send(capsuleCardScale())
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }.distinctUntilChanged()

    /**
     * \u7528\u6237\u70b9\u4e86\u300c\u5b8c\u5168\u9000\u51fa\u300d,\u8981\u5230\u4e0b\u6b21\u6253\u5f00 Orbit \u7684\u754c\u9762\u4e3a\u6b62([com.orbit.assistant.OrbitQuit])\u3002
     * \u5728\u8fd9\u671f\u95f4\u8fdb\u7a0b\u53ef\u80fd\u88ab\u65e0\u969c\u788d\u670d\u52a1\u91cd\u65b0\u62c9\u8d77:\u80f6\u56ca\u4e0d\u753b\u3001\u540e\u53f0\u670d\u52a1\u4e0d\u8865\u8d77\u3001\u81ea\u52a8\u6062\u590d\u4e5f\u4e0d\u505a,\u76f4\u5230\u7528\u6237\u81ea\u5df1\u6253\u5f00 App\u3002
     */
    fun quitRequested(): Boolean = prefs.getBoolean(QUIT_REQUESTED, false)

    fun setQuitRequested(on: Boolean) {
        prefs.edit().putBoolean(QUIT_REQUESTED, on).commit()
    }

    /** \u9000\u51fa\u6807\u8bb0\u7684\u5f53\u524d\u503c,\u4e4b\u540e\u6bcf\u6b21\u6539\u52a8\u518d\u53d1\u4e00\u6b21\u3002 */
    fun quitChanges(): Flow<Boolean> = callbackFlow {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == null || key == QUIT_REQUESTED) trySend(quitRequested())
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        send(quitRequested())
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }.distinctUntilChanged()

    /** \u80f6\u56ca\u505c\u5728\u54ea:\u5de6\u8fb9\u8fd8\u662f\u53f3\u8fb9\u3001\u9ad8\u5ea6\u5360\u53ef\u6446\u8303\u56f4\u7684\u6bd4\u4f8b;\u6ca1\u62d6\u8fc7\u65f6\u5728\u53f3\u4e0a\u89d2\u3002 */
    fun capsuleDock(): CapsuleDock = CapsuleDock(
        if (prefs.getString(CAPSULE_SIDE, null) == DockSide.Left.name) DockSide.Left else DockSide.Right,
        prefs.getFloat(CAPSULE_HEIGHT, 0f).coerceIn(0f, 1f),
    )

    fun setCapsuleDock(dock: CapsuleDock) {
        prefs.edit().putString(CAPSULE_SIDE, dock.side.name).putFloat(CAPSULE_HEIGHT, dock.fraction).apply()
    }

    /**
     * \u5c55\u5f00\u7684\u5361\u7247\u505c\u5728\u54ea:\u4e0a\u8fb9\u5728\u53ef\u6446\u8303\u56f4\u91cc\u7684\u6bd4\u4f8b(\u89c1 [com.orbit.assistant.capsule.CardDocking.release]);\u6ca1\u8bb0\u8fc7\u65f6\u6700\u9ad8\u7684\u5361\u7247\u5728\u6b63\u4e2d\u3002
     * \u4ee5\u524d\u6309\u56fa\u5b9a\u9ad8\u7684\u5361\u7247\u8bb0\u7684\u6bd4\u4f8b\u6b63\u597d\u5c31\u662f\u5b83\u7684\u4e0a\u8fb9\u6bd4\u4f8b,\u7167\u6837\u8bfb\u3002
     */
    fun capsuleCardFraction(): Float = prefs.getFloat(CAPSULE_CARD_HEIGHT, CardDocking.DEFAULT_FRACTION).coerceIn(0f, 1f)

    fun setCapsuleCardFraction(fraction: Float) {
        prefs.edit().putFloat(CAPSULE_CARD_HEIGHT, fraction.coerceIn(0f, 1f)).apply()
    }

    companion object {
        const val PREFS = "feature_flags"
        private const val SCHEDULED_QUIET_HOURS = "scheduled_quiet_hours"
        /** \u6bcf\u4e2a\u4efb\u52a1\u6b65\u6570\u4e0a\u9650\u80fd\u8bbe\u7684\u6700\u5927\u503c;0/null \u8868\u793a\u4e0d\u9650\u5236\u3002 */
        const val MAX_TASK_STEP_LIMIT = 500
        /** \u5b9a\u65f6\u4efb\u52a1\u6700\u957f\u8fd0\u884c\u65f6\u95f4\u53ef\u9009\u7684\u51e0\u6863(\u5206\u949f)\u3002 */
        val TRIGGER_RUN_MINUTES = listOf(15, 30, 60, 120)
        /** \u6bcf\u4efb\u52a1\u6c99\u7bb1\u547d\u4ee4\u7d2f\u8ba1\u65f6\u957f\u53ef\u9009\u7684\u51e0\u6863(\u5206\u949f)\u3002 */
        val SANDBOX_BUDGET_MINUTES = listOf(30, 60, 120, 240)
        /** \u6bcf\u4efb\u52a1\u6c99\u7bb1\u547d\u4ee4\u7d2f\u8ba1\u65f6\u957f\u6ca1\u8bbe(\u6216\u5b58\u4e86\u6863\u4f4d\u5916\u7684\u503c)\u65f6\u6309\u8fd9\u4e2a\u7b97,\u4e0e core \u7684 [SANDBOX_BUDGET_MS] \u4e00\u81f4\u3002 */
        val DEFAULT_SANDBOX_BUDGET_MINUTES = (com.orbit.assistant.core.cap.sandbox.SANDBOX_BUDGET_MS / 60_000L).toInt()
        /** \u5355\u4e2a\u4e0a\u4f20\u6587\u4ef6\u4f53\u79ef\u53ef\u9009\u7684\u51e0\u6863(MB)\u3002 */
        val ATTACHMENT_FILE_LIMIT_MB = listOf(200, 512, 1024, 2048)
        /** \u5355\u6587\u4ef6\u4e0a\u9650\u6ca1\u8bbe(\u6216\u5b58\u4e86\u6863\u4f4d\u5916\u7684\u503c)\u65f6\u6309\u8fd9\u4e2a\u7b97,\u4e0e Attachments.MAX_BYTES \u4e00\u81f4\u3002 */
        val DEFAULT_ATTACHMENT_FILE_LIMIT_MB = (com.orbit.assistant.cap.sandbox.Attachments.MAX_BYTES shr 20).toInt()
        /** \u5355\u4e2a\u5de5\u4f5c\u533a\u7a7a\u95f4\u53ef\u9009\u7684\u51e0\u6863(GB)\u3002 */
        val WORKSPACE_LIMIT_GB = listOf(4, 8, 16, 32)
        /** \u5de5\u4f5c\u533a\u4e0a\u9650\u6ca1\u8bbe(\u6216\u5b58\u4e86\u6863\u4f4d\u5916\u7684\u503c)\u65f6\u6309\u8fd9\u4e2a\u7b97,\u4e0e Attachments.WORKSPACE_MAX \u4e00\u81f4\u3002 */
        val DEFAULT_WORKSPACE_LIMIT_GB = (com.orbit.assistant.cap.sandbox.Attachments.WORKSPACE_MAX shr 30).toInt()
        private const val SPEED_FLAGS = "speed_flags"
        /**
         * \u63d0\u901f\u5f00\u5173\u9ed8\u8ba4\u503c\u7684\u5347\u7ea7,\u6309\u5148\u540e\u5404\u505a\u4e00\u6b21(\u952e\u8bb0\u4e0b\u505a\u8fc7\u6ca1\u6709):v2 \u6253\u5f00\u5206\u7ea7\u8bfb\u5c4f\u3001\u8fde\u7eed\u64cd\u4f5c\u3001\u6309\u9700\u770b\u56fe;
         * v3 \u6253\u5f00\u7ecf\u9a8c\u56de\u653e(\u5b66\u4e60\u6539\u770b\u7ed3\u5c40\u5224\u5b9a\u4e4b\u540e\u8def\u7ebf\u624d\u8bb0\u5f97\u4e0b\u6765);v4 \u6253\u5f00\u5927\u5c0f\u6a21\u578b\u5206\u5de5(\u6ca1\u914d\u8f7b\u91cf\u6a21\u578b\u65f6\u7a7a\u8f6c,\u914d\u4e86\u5c31\u7701\u94b1);
         * v5 \u6253\u5f00\u754c\u9762\u5143\u7d20\u538b\u6210\u8868(\u91cd\u590d\u5b57\u6bb5\u9996\u5c4f\u538b\u6210\u5217,\u7701 token)\u3002
         */
        private val SPEED_UPGRADES: List<Pair<String, (SpeedFlags) -> SpeedFlags>> = listOf(
            "speed_defaults_applied_v2" to { f -> f.copy(inlineScreen = true, batchSteps = true, adaptiveVision = true) },
            "speed_defaults_applied_v3" to { f -> f.copy(replay = true) },
            "speed_defaults_applied_v4" to { f -> f.copy(lightSteps = true) },
            "speed_defaults_applied_v5" to { f -> f.copy(tablesAtBirth = true) },
        )
        private const val PARALLEL_MAX = "parallel_max"
        private const val TASK_STEP_LIMIT = "task_step_limit"
        private const val TRIGGER_RUN_LIMIT = "trigger_run_limit_minutes"
        private const val SANDBOX_BUDGET_LIMIT = "sandbox_budget_limit_minutes"
        private const val ATTACHMENT_FILE_LIMIT = "attachment_file_limit_mb"
        private const val WORKSPACE_LIMIT = "workspace_limit_gb"
        private const val TASK_TOKEN_BUDGET = "task_token_budget"
        private const val PROACTIVE_DAILY_TOKEN_BUDGET = "proactive_daily_token_budget"
        private const val KEEP_SCREEN_ON = "keep_screen_on"
        private const val EXCLUDE_FROM_RECENTS = "exclude_from_recents"
        private const val SHOW_TASK_COST = "show_task_cost"
        private const val TOKEN_SAVER = "token_saver"
        private const val WAKE_WORD = "wake_word"
        private const val MUTE_TARGET = "mute_target"
        private const val OPERATING_PACE = "operating_pace"
        private const val APP_PACE_OVERRIDES = "app_pace_overrides"
        private const val AUTO_ARCHIVE_DAYS = "auto_archive_days"
        private const val SELF_CONFIG = "self_config"
        private const val SELF_OPERATE = "self_operate"
        private const val DEVICE_FILES = "device_files"
        private const val PIP_OPERATE = "pip_operate"
        private const val EXTERNAL_SCHEDULE = "external_schedule"
        private const val PROACTIVE = "proactive"
        private const val PERSONA = "persona"
        private const val THEME_MODE = "theme_mode"
        private const val PERSONAL_START = "personal_start"
        private const val THEME_ACCENT = "theme_accent"
        private const val SKIN_VERSION = "skin_version"
        private const val SKIN_SCRIM = "skin_scrim"
        private const val SKIN_BLUR = "skin_blur"
        private const val SKIN_FOCUS = "skin_focus"
        private const val SKIN_ACCENT_FOLLOW = "skin_accent_follow"
        private const val SKIN_HUE = "skin_hue"
        private val SKIN_KEYS = setOf(SKIN_VERSION, SKIN_SCRIM, SKIN_BLUR, SKIN_FOCUS, SKIN_ACCENT_FOLLOW, SKIN_HUE)
        private const val CAPSULE_MODE = "capsule_mode"
        private const val CAPSULE_RESUME_MODE = "capsule_resume_mode"
        private const val CAPSULE_HIDE_AT_EDGE = "capsule_hide_at_edge"
        private const val CAPSULE_HIDE_FULLSCREEN = "capsule_hide_fullscreen"
        private const val CAPSULE_IDLE_OPACITY = "capsule_idle_opacity"
        private const val CAPSULE_CARD_SCALE = "capsule_card_scale"
        private const val QUIT_REQUESTED = "quit_requested"
        private const val CAPSULE_SIDE = "capsule_side"
        private const val CAPSULE_HEIGHT = "capsule_height"
        private const val CAPSULE_CARD_HEIGHT = "capsule_card_height"

        fun get(context: Context) = FeatureFlags(context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE))
    }
}
