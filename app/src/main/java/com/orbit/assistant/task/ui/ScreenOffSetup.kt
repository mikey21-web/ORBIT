package com.orbit.assistant.task.ui

import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import android.app.ActivityManager
import android.app.KeyguardManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.orbit.assistant.R
import com.orbit.assistant.device.ui.DeviceAccessSection
import com.orbit.assistant.i18n.tr
import com.orbit.assistant.settings.DeviceAccessSettings
import com.orbit.assistant.task.TriggerRuntime
import com.orbit.assistant.ui.components.FooterNote
import com.orbit.assistant.ui.components.GroupCard
import com.orbit.assistant.ui.components.GroupLabel
import com.orbit.assistant.ui.components.ListRow
import com.orbit.assistant.ui.components.OrbitDialog
import com.orbit.assistant.ui.components.RowChevron
import com.orbit.assistant.ui.components.RowValue
import com.orbit.assistant.ui.components.ValueTone
import com.orbit.assistant.ui.theme.OrbitIcons

/**
 * \u300c\u7184\u5c4f\u65f6\u8fd0\u884c\u300d:\u5217\u51fa\u8ba1\u5212\u7184\u5c4f\u3001\u9501\u5c4f\u65f6\u6309\u65f6\u8dd1\u8981\u7684\u4e09\u9879(\u7cbe\u786e\u95f9\u949f\u3001\u7535\u6c60\u7b56\u7565\u3001\u9501\u5c4f\u89e3\u9501),\u54ea\u9879\u6ca1\u597d\u70b9\u54ea\u9879\u53bb\u5904\u7406\u3002
 * \u53ea\u8bfb\u72b6\u6001\u3001\u8df3\u5230\u7cfb\u7edf\u6807\u51c6\u8bbe\u7f6e\u9875;\u89e3\u9501\u51ed\u636e\u5728\u5e26 FLAG_SECURE \u7684\u5bf9\u8bdd\u6846\u91cc\u7528 [DeviceAccessSection] \u8bbe,\u548c\u4efb\u52a1\u8fd0\u884c\u9875\u540c\u4e00\u5957\u3002
 * [showAlarm] \u4e3a false \u65f6\u4e0d\u5217\u7cbe\u786e\u95f9\u949f(\u8ba1\u5212\u9875\u9876\u4e0a\u5df2\u6709\u90a3\u5f20\u63d0\u793a\u5361)\u3002
 */
@Composable
internal fun ScreenOffSetupCard(settings: DeviceAccessSettings, showAlarm: Boolean = true) {
    val context = LocalContext.current
    val config by settings.config.collectAsState()
    // \u4ece\u7cfb\u7edf\u8bbe\u7f6e\u56de\u6765\u65f6\u91cd\u8bfb:\u521a\u6539\u7684\u6743\u9650\u3001\u7535\u6c60\u7b56\u7565\u3001\u9501\u5c4f\u65b9\u5f0f\u8981\u7acb\u523b\u53cd\u6620\u51fa\u6765
    var resumes by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        resumes++
        onPauseOrDispose {}
    }
    val system = remember(resumes) { readSystem(context) }
    val readiness = ScreenOffReadiness(system.exactAlarm, system.battery, unlockReadiness(config, system.deviceSecure))
    var configuring by remember { mutableStateOf(false) }
    var openFailed by remember { mutableStateOf(false) }
    fun open(vararg intents: Intent) {
        openFailed = !openFirst(context, *intents)
    }
    val appDetails = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))

    GroupLabel(tr(R.string.plans_screen_off_title))
    GroupCard {
        if (showAlarm) {
            ListRow(
                OrbitIcons.Alarm, tr(R.string.plans_screen_off_alarm), first = true,
                onClick = { open(TriggerRuntime.exactAlarmSettings(context), appDetails) },
                modifier = Modifier.testTag("plan-screen-off-alarm"),
            ) {
                RowValue(tr(if (readiness.exactAlarm) R.string.state_on else R.string.state_off),
                    if (readiness.exactAlarm) ValueTone.Ok else ValueTone.Warn)
                RowChevron()
            }
        }
        ListRow(
            OrbitIcons.Leaf, tr(R.string.plans_screen_off_battery), first = !showAlarm,
            subtitle = if (readiness.battery == PlanBatteryPolicy.Restricted) tr(R.string.plans_screen_off_battery_restricted_sub) else null,
            // \u53d7\u9650\u8981\u5728\u5e94\u7528\u8be6\u60c5\u7684\u7535\u6c60\u9875\u91cc\u6539;\u5176\u4f59\u53bb\u7cfb\u7edf\u6807\u51c6\u7684\u300c\u7535\u6c60\u4f18\u5316\u300d\u5217\u8868
            onClick = {
                if (readiness.battery == PlanBatteryPolicy.Restricted) open(appDetails)
                else open(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS), appDetails)
            },
            modifier = Modifier.testTag("plan-screen-off-battery"),
        ) {
            when (readiness.battery) {
                PlanBatteryPolicy.Restricted -> RowValue(tr(R.string.plans_screen_off_battery_restricted), ValueTone.Bad)
                PlanBatteryPolicy.Managed -> RowValue(tr(R.string.plans_screen_off_battery_optimized))
                PlanBatteryPolicy.Unrestricted -> RowValue(tr(R.string.plans_screen_off_battery_unrestricted), ValueTone.Ok)
                PlanBatteryPolicy.Unknown -> Unit
            }
            RowChevron()
        }
        ListRow(
            OrbitIcons.Lock, tr(R.string.plans_screen_off_unlock),
            subtitle = tr(when (readiness.unlock) {
                PlanUnlockReadiness.Ready -> R.string.plans_screen_off_ready
                PlanUnlockReadiness.NeedsCredential -> R.string.plans_screen_off_needs_setup
                PlanUnlockReadiness.Blocked -> R.string.plans_screen_off_blocked
                PlanUnlockReadiness.Off -> R.string.plans_screen_off_disabled
            }),
            onClick = { configuring = true },
            modifier = Modifier.testTag("plan-screen-off-unlock"),
        ) {
            when (readiness.unlock) {
                PlanUnlockReadiness.Ready -> RowValue(tr(R.string.state_on), ValueTone.Ok)
                PlanUnlockReadiness.NeedsCredential, PlanUnlockReadiness.Blocked -> RowValue(tr(R.string.plans_screen_off_fix), ValueTone.Warn)
                PlanUnlockReadiness.Off -> RowValue(tr(R.string.state_off))
            }
            RowChevron()
        }
    }
    FooterNote(tr(if (openFailed) R.string.plans_screen_off_open_failed else R.string.plans_screen_off_foot))

    if (configuring) ScreenOffUnlockDialog(settings, onDismiss = { configuring = false })
}

/**
 * \u89e3\u9501\u8bbe\u7f6e\u5bf9\u8bdd\u6846\u3002\u5bf9\u8bdd\u6846\u662f\u72ec\u7acb\u7a97\u53e3,\u6d3b\u52a8\u7a97\u53e3\u4e0a\u7684 FLAG_SECURE \u7ba1\u4e0d\u5230\u5b83:\u8fd9\u91cc\u81ea\u5df1\u5f00 [SecureFlagPolicy.SecureOn],
 * \u8f93\u5165\u51ed\u636e\u65f6\u4e0d\u8fdb\u622a\u56fe\u3001\u5f55\u5c4f\u548c\u6700\u8fd1\u4efb\u52a1\u7f29\u7565\u56fe\u3002\u5f00\u5173\u548c\u51ed\u636e\u7684\u4fdd\u5b58\u5931\u8d25\u7531 [DeviceAccessSection] \u81ea\u5df1\u663e\u793a\u3002
 */
@Composable
private fun ScreenOffUnlockDialog(settings: DeviceAccessSettings, onDismiss: () -> Unit) {
    OrbitDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr(R.string.plans_screen_off_unlock)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                DeviceAccessSection(settings, localTasks = true)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss, modifier = Modifier.testTag("plan-screen-off-done")) { Text(tr(R.string.done)) } },
        properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
    )
}

private data class SystemState(val exactAlarm: Boolean, val battery: PlanBatteryPolicy, val deviceSecure: Boolean)

private fun readSystem(context: Context): SystemState {
    val battery = runCatching {
        val activity = context.getSystemService(ActivityManager::class.java)
        val power = context.getSystemService(PowerManager::class.java)
        when {
            activity?.isBackgroundRestricted == true -> PlanBatteryPolicy.Restricted
            power == null -> PlanBatteryPolicy.Unknown
            power.isIgnoringBatteryOptimizations(context.packageName) -> PlanBatteryPolicy.Unrestricted
            else -> PlanBatteryPolicy.Managed
        }
    }.getOrDefault(PlanBatteryPolicy.Unknown)
    // \u8bfb\u4e0d\u5230\u5c31\u5f53\u8bbe\u4e86\u9501\u5c4f\u5bc6\u7801:\u5b81\u53ef\u591a\u63d0\u793a\u4e00\u53e5\u53bb\u5b58\u51ed\u636e,\u4e5f\u4e0d\u8bef\u62a5\u300c\u5df2\u5c31\u7eea\u300d
    val secure = runCatching { context.getSystemService(KeyguardManager::class.java)?.isDeviceSecure }.getOrNull() ?: true
    return SystemState(TriggerRuntime.canScheduleExactly(context), battery, secure)
}

/** \u4f9d\u6b21\u5c1d\u8bd5\u7cfb\u7edf\u6807\u51c6\u8bbe\u7f6e\u9875,\u6253\u5f00\u4e00\u4e2a\u5c31\u505c;\u90fd\u6253\u4e0d\u5f00\u8fd4\u56de false\u3002 */
private fun openFirst(context: Context, vararg intents: Intent): Boolean {
    for (intent in intents) {
        try {
            context.startActivity(intent)
            return true
        } catch (_: ActivityNotFoundException) {
            // \u8fd9\u4e2a\u673a\u578b\u6ca1\u6709\u8fd9\u4e00\u9875,\u8bd5\u4e0b\u4e00\u9875
        } catch (_: SecurityException) {
            // \u4e2a\u522b\u7cfb\u7edf\u4e0d\u8ba9\u7b2c\u4e09\u65b9\u6253\u5f00\u8fd9\u4e00\u9875,\u8bd5\u4e0b\u4e00\u9875
        }
    }
    return false
}
