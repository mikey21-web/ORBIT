package com.orbit.assistant.settings.ui

import com.orbit.assistant.R
import com.orbit.assistant.i18n.tr
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.orbit.assistant.core.agent.SpeedFlags
import com.orbit.assistant.ui.components.FooterNote
import com.orbit.assistant.ui.components.GroupCard
import com.orbit.assistant.ui.components.GroupLabel
import com.orbit.assistant.ui.components.ListRow
import com.orbit.assistant.ui.components.OrbitSwitch
import com.orbit.assistant.ui.components.PageScaffold
import com.orbit.assistant.ui.components.RowChevron
import com.orbit.assistant.task.ui.RunMetricsCopy
import com.orbit.assistant.task.ui.TraceSettingsRows

/** \u4e00\u4e2a\u5de5\u7a0b\u5f00\u5173:[id] \u7528\u4f5c\u6d4b\u8bd5\u6807\u7b7e,[change] \u7b97\u51fa\u6539\u8fc7\u8fd9\u4e00\u9879\u4e4b\u540e\u7684\u6574\u7ec4\u5f00\u5173\u3002 */
data class DevSwitch(
    val id: String, val title: String, val subtitle: String, val checked: Boolean, val change: (Boolean) -> SpeedFlags,
)

/** \u5f00\u53d1\u8005\u9009\u9879\u7684\u4e24\u7ec4:\u901f\u5ea6(\u5df2\u9a8c\u8bc1\u3001\u9ed8\u8ba4\u591a\u534a\u5f00\u7740)\u548c\u5b9e\u9a8c(\u9ed8\u8ba4\u5173)\u3002\u5f00\u5173\u7684\u503c\u4e0e\u5b58\u50a8([SpeedFlags])\u4e0d\u53d8\u3002 */
object DeveloperSwitches {
    fun speed(flags: SpeedFlags): List<DevSwitch> = listOf(
        DevSwitch("adaptive-vision", tr(R.string.dev_adaptive), tr(R.string.dev_adaptive_sub), flags.adaptiveVision) { flags.copy(adaptiveVision = it) },
        DevSwitch("inline-screen", tr(R.string.dev_inline), tr(R.string.dev_inline_sub), flags.inlineScreen) { flags.copy(inlineScreen = it) },
        DevSwitch("batch-steps", tr(R.string.dev_batch), tr(R.string.dev_batch_sub), flags.batchSteps) { flags.copy(batchSteps = it) },
        DevSwitch("deep-links", tr(R.string.dev_deep_links), tr(R.string.dev_deep_links_sub), flags.deepLinks) { flags.copy(deepLinks = it) },
        DevSwitch("light-steps", tr(R.string.dev_light), tr(R.string.dev_light_sub), flags.lightSteps) { flags.copy(lightSteps = it) },
    )

    fun experimental(flags: SpeedFlags): List<DevSwitch> = listOf(
        DevSwitch("replay", tr(R.string.dev_replay), tr(R.string.dev_replay_sub), flags.replay) { flags.copy(replay = it) },
        DevSwitch("parallel-tasks", tr(R.string.dev_parallel), tr(R.string.dev_parallel_sub), flags.parallelTasks) { flags.copy(parallelTasks = it) },
        DevSwitch("structured-compaction", tr(R.string.dev_compaction), tr(R.string.dev_compaction_sub), flags.structuredCompaction) { flags.copy(structuredCompaction = it) },
        DevSwitch("tables-at-birth", tr(R.string.dev_screen_tables), tr(R.string.dev_screen_tables_sub), flags.tablesAtBirth) { flags.copy(tablesAtBirth = it) },
    )
}

/** \u300c\u505a\u4e8b\u65b9\u5f0f\u300d\u4e00\u7ec4:\u4efb\u52a1\u8fd0\u884c\u9875\u91cc\u7684\u8be2\u95ee / \u81ea\u4e3b\u5168\u5c40\u5f00\u5173\u3002 */
object AutonomyCopy {
    val GROUP: String get() = tr(R.string.dev_group)
    val TITLE: String get() = tr(R.string.dev_autonomy)
    val SUBTITLE: String get() = tr(R.string.dev_autonomy_sub)
}

val DEVELOPER_NOTE: String get() = tr(R.string.dev_note)

/** \u5f53\u524d\u770b\u56fe\u6a21\u578b\u7684\u300c\u770b\u56fe\u5b9a\u4f4d\u5df2\u9a8c\u8bc1\u300d:[model] \u662f\u5b83\u7684\u6a21\u578b\u540d\u3002 */
data class GroundingSetting(val model: String, val verified: Boolean)

object GroundingCopy {
    val GROUP: String get() = tr(R.string.cap_vision)
    val TITLE: String get() = tr(R.string.dev_grounding)

    fun subtitle(model: String) = tr(R.string.dev_grounding_sub, model)
}

/**
 * \u8bbe\u7f6e › \u9ad8\u7ea7\u4e0e\u5176\u4ed6 › \u5f00\u53d1\u8005\u9009\u9879:\u901f\u5ea6\u548c\u5b9e\u9a8c\u4e24\u7ec4\u5f00\u5173;
 * \u6709\u770b\u56fe\u6a21\u578b\u65f6\u53e6\u6709\u5b83\u7684\u300c\u770b\u56fe\u5b9a\u4f4d\u5df2\u9a8c\u8bc1\u300d([grounding] \u4e3a null \u65f6\u4e0d\u663e\u793a);\u6700\u540e\u662f\u300c\u8fd0\u884c\u7edf\u8ba1\u300d\u7684\u5165\u53e3([onOpenRunStats] \u4e3a null \u65f6\u4e0d\u663e\u793a)\u3002
 * [scrollState] \u7531\u5207\u9875\u7684\u4e00\u65b9\u7ed9\u8fdb\u6765,\u4ece\u300c\u8fd0\u884c\u7edf\u8ba1\u300d\u300c\u8bbe\u5907\u76ee\u5f55\u300d\u56de\u6765\u624d\u505c\u5728\u539f\u6765\u7684\u4f4d\u7f6e\u3002
 */
@Composable
fun DeveloperOptionsScreen(
    speed: SpeedFlags,
    onSpeed: (SpeedFlags) -> Unit,
    onBack: () -> Unit,
    grounding: GroundingSetting? = null,
    onGrounding: (Boolean) -> Unit = {},
    onOpenRunStats: (() -> Unit)? = null,
    deviceFiles: Boolean = false,
    onDeviceFiles: (Boolean) -> Unit = {},
    onDeviceDirectories: (() -> Unit)? = null,
    scrollState: ScrollState = rememberScrollState(),
) {
    PageScaffold(tr(R.string.settings_developer), onBack, scrollState = scrollState) {
        GroupLabel(tr(R.string.dev_speed))
        SwitchGroup(DeveloperSwitches.speed(speed), onSpeed)
        GroupLabel(tr(R.string.dev_experiments))
        SwitchGroup(DeveloperSwitches.experimental(speed), onSpeed) {
            ListRow(null, tr(R.string.dev_device_files), note = tr(R.string.dev_device_files_sub), onClick = { onDeviceFiles(!deviceFiles) }) {
                OrbitSwitch(deviceFiles, onDeviceFiles, Modifier.testTag("dev-device-files"))
            }
            if (onDeviceDirectories != null) {
                ListRow(null, tr(R.string.device_dirs_entry), onClick = onDeviceDirectories) { RowChevron() }
            }
        }
        if (grounding != null) {
            GroupLabel(GroundingCopy.GROUP)
            GroupCard {
                ListRow(null, GroundingCopy.TITLE, GroundingCopy.subtitle(grounding.model), first = true, onClick = { onGrounding(!grounding.verified) }) {
                    OrbitSwitch(grounding.verified, onGrounding, Modifier.testTag("dev-grounding-verified"))
                }
            }
        }
        GroupLabel(tr(R.string.dev_run_log))
        GroupCard {
            TraceSettingsRows()
            if (onOpenRunStats != null) {
                ListRow(null, RunMetricsCopy.STATS_TITLE, onClick = onOpenRunStats) { RowChevron() }
            }
        }
        FooterNote(DEVELOPER_NOTE)
    }
}

@Composable
private fun SwitchGroup(switches: List<DevSwitch>, onSpeed: (SpeedFlags) -> Unit, extra: @Composable () -> Unit = {}) {
    GroupCard {
        switches.forEachIndexed { i, s ->
            // \u6574\u884c\u90fd\u80fd\u70b9:\u5f00\u5173\u5c0f,\u884c\u5927
            ListRow(null, s.title, s.subtitle, first = i == 0, onClick = { onSpeed(s.change(!s.checked)) }) {
                OrbitSwitch(s.checked, { onSpeed(s.change(it)) }, Modifier.testTag("dev-${s.id}"))
            }
        }
        extra()
    }
}
