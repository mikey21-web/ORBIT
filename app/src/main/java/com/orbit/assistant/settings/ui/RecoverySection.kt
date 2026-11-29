package com.orbit.assistant.settings.ui

import com.orbit.assistant.R
import com.orbit.assistant.i18n.tr
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.orbit.assistant.core.device.shell.AutoOnBlock
import com.orbit.assistant.core.device.shell.BuiltinShellStatus
import com.orbit.assistant.core.device.shell.HelperRestart
import com.orbit.assistant.core.device.shell.PermissionResult
import com.orbit.assistant.core.device.shell.RecoveryCapability
import com.orbit.assistant.core.device.shell.RecoveryConsent
import com.orbit.assistant.core.device.shell.RepairOutcome
import com.orbit.assistant.core.device.shell.RestoreOutcome
import com.orbit.assistant.cap.phone.PhoneServices
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import com.orbit.assistant.ui.components.GroupCard
import com.orbit.assistant.ui.components.ListRow
import com.orbit.assistant.ui.components.RowChevron
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.ui.theme.OrbitIcons
import com.orbit.assistant.ui.components.OrbitSwitch
import com.orbit.assistant.ui.theme.OrbitType

/**
 * \u8bbe\u7f6e › \u6062\u590d\u4e0e\u4fee\u590d \u91cc\u624b\u673a\u64cd\u4f5c\u7684\u51e0\u4e2a\u6388\u6743\u5f00\u5173\u7684\u6587\u5b57(\u7eaf\u51fd\u6570,\u4fbf\u4e8e\u6d4b\u8bd5)\u3002\u548c\u5f15\u5bfc\u9875\u4e00\u6837\u8bf4\u5927\u767d\u8bdd,
 * \u6bcf\u4e00\u9879\u90fd\u5199\u6e05\u695a\u6253\u5f00\u540e Orbit \u4f1a\u505a\u4ec0\u4e48\u3001\u600e\u4e48\u5173;\u8bf4\u660e\u4e00\u76f4\u5199\u5728\u5f00\u5173\u4e0b\u9762\u3002\u90fd\u9ed8\u8ba4\u6253\u5f00,\u914d\u597d\u624b\u673a\u64cd\u4f5c\u540e Orbit \u81ea\u5df1\u8865\u4e0a\u3002
 */
object RecoveryCopy {
    data class SwitchCopy(val title: String, val subtitle: String, val explain: String)

    fun switch(c: RecoveryCapability): SwitchCopy = when (c) {
        RecoveryCapability.Accessibility -> SwitchCopy(
            tr(R.string.rec_a11y),
            tr(R.string.rec_default_on),
            tr(R.string.rec_a11y_body),
        )
        RecoveryCapability.BatteryWhitelist -> SwitchCopy(
            tr(R.string.rec_battery),
            tr(R.string.rec_default_on),
            tr(R.string.rec_battery_body),
        )
        RecoveryCapability.RestoreAfterReboot -> SwitchCopy(
            tr(R.string.rec_boot),
            tr(R.string.rec_default_on),
            tr(R.string.rec_boot_body),
        )
        RecoveryCapability.AutoWirelessDebugging -> SwitchCopy(
            tr(R.string.rec_auto_wireless),
            tr(R.string.rec_default_on),
            tr(R.string.rec_auto_wireless_body),
        )
    }

    val NEED_SETUP: String get() = tr(R.string.rec_need_setup)
    val FAILED: String get() = tr(R.string.rec_failed)
    val WORKING: String get() = tr(R.string.rec_working)
    val LEARN: String get() = tr(R.string.rec_learn_what)

    /** \u5f00\u5173\u62e8\u52a8\u540e\u7684\u4e00\u884c\u53cd\u9988;\u6210\u529f\u65f6\u4e0d\u591a\u8bf4\u3002 */
    fun result(r: PermissionResult): String? = when (r) {
        PermissionResult.Done -> null
        PermissionResult.NoRunner -> NEED_SETUP
        is PermissionResult.Failed -> FAILED
    }

    /** \u8981\u9760\u914d\u5bf9\u8fc7\u7684\u65e0\u7ebf\u8c03\u8bd5\u624d\u8d77\u4f5c\u7528\u7684\u51e0\u9879:\u53ea\u7528 USB \u542f\u52a8\u547d\u4ee4\u8d77\u8fc7\u52a9\u624b\u65f6\u7528\u4e0d\u4e0a\u3002 */
    private val NEEDS_PAIRING = setOf(RecoveryCapability.RestoreAfterReboot, RecoveryCapability.AutoWirelessDebugging)

    /**
     * \u9ed8\u8ba4\u6253\u5f00\u3001\u8fd8\u6ca1\u751f\u6548\u7684\u90a3\u4e00\u9879\u4e0b\u9762\u8bf4\u4e00\u53e5:\u6ca1\u914d\u597d\u624b\u673a\u64cd\u4f5c\u5c31\u63d0\u793a\u5148\u5b8c\u6210\u8bbe\u7f6e(\u914d\u597d\u540e\u81ea\u52a8\u6253\u5f00),
     * \u81ea\u52a8\u6253\u5f00\u6ca1\u6210\u529f\u5c31\u7167\u5b9e\u8bf4;\u751f\u6548\u4e86\u6216\u7528\u6237\u5173\u6389\u4e86\u4e0d\u591a\u8bf4\u3002
     * \u52a9\u624b\u53ea\u7528 USB \u542f\u52a8\u547d\u4ee4\u8d77\u8fc7([HelperRestart.UsbCommand])\u65f6,\u9760\u65e0\u7ebf\u8c03\u8bd5\u91cd\u8d77\u52a9\u624b\u7684\u4e24\u9879\u8bf4\u6e05\u7528\u4e0d\u4e0a\u3001\u91cd\u542f\u540e\u8981\u518d\u8fd0\u884c\u547d\u4ee4\u3002
     */
    fun pending(
        c: RecoveryCapability, consent: RecoveryConsent, paired: Boolean, autoFailed: Set<RecoveryCapability>,
        restart: HelperRestart = HelperRestart.None,
    ): String? = when {
        !consent.wants(c) -> null
        restart == HelperRestart.UsbCommand && c in NEEDS_PAIRING -> tr(R.string.rec_needs_pairing)
        restart == HelperRestart.Shizuku && c in NEEDS_PAIRING -> tr(R.string.rec_shizuku_no_wireless)
        consent.isApplied(c) -> null
        !paired -> NEED_SETUP
        c in autoFailed -> FAILED
        else -> null
    }

    /** \u300c\u66ff\u6211\u6253\u5f00\u65e0\u969c\u788d\u300d\u4e0b\u9762,\u4e0a\u6b21\u81ea\u52a8\u91cd\u542f\u65e0\u969c\u788d\u670d\u52a1\u6210\u529f\u7684\u65f6\u95f4;\u6ca1\u6210\u529f\u65f6\u4e0d\u8bf4,\u754c\u9762\u9876\u4e0a\u7684\u63d0\u793a\u7167\u65e7\u7ed9\u624b\u52a8\u5904\u7406\u7684\u529e\u6cd5\u3002 */
    fun restarted(o: RepairOutcome?, zone: ZoneId = ZoneId.systemDefault()): String? =
        o?.takeIf { it.restarted }?.let { tr(R.string.rec_restarted_at, HH_MM.format(Instant.ofEpochMilli(it.atMillis).atZone(zone))) }

    private val HH_MM = DateTimeFormatter.ofPattern("HH:mm")

    /** \u300c\u81ea\u52a8\u6253\u5f00\u65e0\u7ebf\u8c03\u8bd5\u300d\u4e0b\u9762,\u66ff\u4f60\u6253\u5f00\u6ca1\u6210\u529f\u3001\u5148\u505c\u4e0b\u7684\u539f\u56e0;\u6ca1\u505c\u4e0b\u4e0d\u591a\u8bf4\u3002 */
    fun autoOnBlocked(b: AutoOnBlock?): String? = when (b) {
        null -> null
        AutoOnBlock.NotAllowedHere -> tr(R.string.rec_not_allowed_here)
        AutoOnBlock.Refused -> tr(R.string.rec_refused)
        AutoOnBlock.GaveUp -> tr(R.string.rec_gave_up)
    }

    /** \u300c\u91cd\u542f\u540e\u81ea\u52a8\u6062\u590d\u300d\u4e0b\u9762,\u4e0a\u6b21\u5f00\u673a\u7684\u7ed3\u679c;\u6b63\u5e38\u6062\u590d\u4e86\u4e0d\u591a\u8bf4\u3002 */
    fun lastRestore(o: RestoreOutcome?): String? = when (o) {
        null, RestoreOutcome.Restored -> null
        RestoreOutcome.PermissionMissing -> tr(R.string.rec_permission_missing)
        RestoreOutcome.SettingUnavailable -> tr(R.string.rec_setting_unavailable)
        RestoreOutcome.NotRecovered -> tr(R.string.rec_not_recovered)
    }
}

/** \u63a5\u4e0a\u771f\u5b9e\u72b6\u6001\u7684\u51e0\u4e2a\u5f00\u5173:\u9009\u62e9\u5b58\u5728 [com.orbit.assistant.settings.RecoverySettings],\u6267\u884c\u8d70\u5df2\u914d\u5bf9\u7684\u8fde\u63a5\u3002 */
@Composable
fun RecoverySwitches() {
    val context = LocalContext.current
    val phone = remember { PhoneServices.of(context) }
    val settings = phone.recoverySettings
    val consent by settings.consent.collectAsState()
    val shell by phone.shellControl.status.collectAsState()
    val autoFailed by phone.recovery.permissions.autoFailed.collectAsState()
    val lastRestore by settings.lastRestore.collectAsState()
    val repaired by phone.recovery.accessibilityRepair.last.collectAsState()
    val autoOnBlocked by phone.shellManager.wirelessAutoOn.blocked.collectAsState()
    var busy by remember { mutableStateOf<RecoveryCapability?>(null) }
    var message by remember { mutableStateOf<Pair<RecoveryCapability, String>?>(null) }
    val notes = RecoveryCapability.entries.mapNotNull { cap ->
        val m = message
        (if (m?.first == cap) m.second else RecoveryCopy.pending(
            cap, consent, shell == BuiltinShellStatus.Running || phone.shellControl.paired, autoFailed, phone.shellControl.restart,
        ))
            ?.let { cap to it }
    }.toMap()
    RecoverySection(
        consent = consent, busy = busy, notes = notes, lastRestore = lastRestore, restartNote = RecoveryCopy.restarted(repaired),
        autoOnNote = RecoveryCopy.autoOnBlocked(autoOnBlocked),
        onToggle = { cap, on ->
            busy = cap
            message = null
            // \u4e0d\u8ddf\u9875\u9762\u8d70:\u7528\u6237\u79bb\u5f00\u8bbe\u7f6e\u9875\u65f6\u547d\u4ee4\u4e5f\u8981\u8dd1\u5b8c,\u9009\u62e9\u624d\u548c\u7cfb\u7edf\u4e00\u81f4
            phone.pairing.scope.launch {
                val r = phone.recovery.permissions.set(cap, on)
                message = RecoveryCopy.result(r)?.let { cap to it }
                busy = null
            }
        },
    )
}

/**
 * \u4e0d\u5e26\u72b6\u6001\u7684\u51e0\u4e2a\u5f00\u5173,\u4fbf\u4e8e\u6d4b\u8bd5\u3002\u5f00\u5173\u663e\u793a\u7528\u6237\u8981\u4e0d\u8981\u8fd9\u4e00\u9879(\u6ca1\u4eb2\u624b\u5173\u6389\u5c31\u662f\u6253\u5f00),\u62e8\u52a8\u76f4\u63a5\u6267\u884c,\u4e0d\u518d\u786e\u8ba4;
 * [notes] \u662f\u67d0\u4e00\u9879\u4e0b\u9762\u7684\u4e00\u884c\u63d0\u793a(\u62e8\u52a8\u7684\u7ed3\u679c\u3001\u8981\u5148\u5b8c\u6210\u8bbe\u7f6e\u3001\u81ea\u52a8\u6253\u5f00\u6ca1\u6210\u529f);
 * [restartNote] \u662f\u300c\u66ff\u6211\u6253\u5f00\u65e0\u969c\u788d\u300d\u4e0b\u9762\u7684\u4e00\u884c\u8bf4\u660e(\u4e0a\u6b21\u81ea\u52a8\u91cd\u542f\u8fc7\u65e0\u969c\u788d\u670d\u52a1);
 * [autoOnNote] \u662f\u300c\u81ea\u52a8\u6253\u5f00\u65e0\u7ebf\u8c03\u8bd5\u300d\u4e0b\u9762\u7684\u4e00\u884c\u8bf4\u660e(\u66ff\u4f60\u6253\u5f00\u6ca1\u6210\u529f\u3001\u5148\u505c\u4e0b\u4e86)\u3002
 */
@Composable
fun RecoverySection(
    consent: RecoveryConsent,
    busy: RecoveryCapability?,
    notes: Map<RecoveryCapability, String>,
    lastRestore: RestoreOutcome?,
    onToggle: (RecoveryCapability, Boolean) -> Unit,
    restartNote: String? = null,
    autoOnNote: String? = null,
) {
    var showExplain by remember { mutableStateOf(false) }
    GroupCard {
        RecoveryCapability.entries.forEachIndexed { i, cap ->
            val copy = RecoveryCopy.switch(cap)
            val on = consent.wants(cap)
            val icon = iconOf(cap)
            ListRow(icon, copy.title, if (busy == cap) RecoveryCopy.WORKING else null, first = i == 0) {
                OrbitSwitch(on, { want -> onToggle(cap, want) }, Modifier.testTag("recovery-${cap.name}"), enabled = busy == null)
            }
            notes[cap]?.let { Note(it, OrbitTheme.colors.bad) }
            if (cap == RecoveryCapability.Accessibility) restartNote?.let { Note(it, OrbitTheme.colors.ink3) }
            if (cap == RecoveryCapability.RestoreAfterReboot && consent.isApplied(cap)) {
                RecoveryCopy.lastRestore(lastRestore)?.let { Note(it, OrbitTheme.colors.warn) }
            }
            if (cap == RecoveryCapability.AutoWirelessDebugging && consent.wants(cap)) autoOnNote?.let { Note(it, OrbitTheme.colors.warn) }
        }
        ListRow(OrbitIcons.Info, RecoveryCopy.LEARN, onClick = { showExplain = !showExplain }) {
            RowChevron()
        }
        if (showExplain) {
            RecoveryCapability.entries.forEach { Note(RecoveryCopy.switch(it).explain, OrbitTheme.colors.ink3) }
        }
    }
}

/** Recents visibility uses the same below-row error presentation as the recovery switches. */
@Composable
fun RecentsExclusionSection(excluded: Boolean, onSet: (Boolean) -> Boolean) {
    var current by remember(excluded) { mutableStateOf(excluded) }
    var failed by remember { mutableStateOf(false) }
    GroupCard {
        ListRow(
            OrbitIcons.EyeOff,
            tr(R.string.rec_exclude_recents),
            tr(R.string.rec_exclude_recents_sub),
            first = true,
        ) {
            OrbitSwitch(
                current,
                { want ->
                    if (onSet(want)) {
                        current = want
                        failed = false
                    } else {
                        failed = true
                    }
                },
                Modifier.testTag("recents-exclusion"),
            )
        }
        if (failed) Note(tr(R.string.rec_exclude_recents_failed), OrbitTheme.colors.bad)
    }
}

private fun iconOf(c: RecoveryCapability): ImageVector = when (c) {
    RecoveryCapability.Accessibility -> OrbitIcons.Hand
    RecoveryCapability.BatteryWhitelist -> OrbitIcons.Sun
    RecoveryCapability.RestoreAfterReboot -> OrbitIcons.Wrench
    RecoveryCapability.AutoWirelessDebugging -> OrbitIcons.Refresh
}

@Composable
private fun Note(text: String, color: Color) {
    Text(text, Modifier.fillMaxWidth().padding(start = 60.dp, end = 16.dp, bottom = 10.dp), style = OrbitType.Hint, color = color)
}
