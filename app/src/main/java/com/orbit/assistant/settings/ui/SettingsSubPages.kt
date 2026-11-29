package com.orbit.assistant.settings.ui

import android.content.Context
import android.content.ContextWrapper
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.orbit.assistant.i18n.tr
import com.orbit.assistant.i18n.trPlural
import com.orbit.assistant.R
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import com.orbit.assistant.settings.FeatureFlags
import com.orbit.assistant.settings.ThemeAccent
import com.orbit.assistant.settings.ThemeMode
import com.orbit.assistant.ui.components.SegmentedControl
import com.orbit.assistant.settings.SkinBlur
import com.orbit.assistant.settings.SkinSpec
import com.orbit.assistant.ui.components.OrbitSwitch
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import com.orbit.assistant.ui.components.OrbitDialog
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.orbit.assistant.ui.components.GroupCard
import com.orbit.assistant.ui.components.ListRow
import com.orbit.assistant.ui.components.PageScaffold
import com.orbit.assistant.ui.components.RowChevron
import com.orbit.assistant.ui.components.RowValue
import com.orbit.assistant.ui.theme.OrbitIcons
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.ui.theme.OrbitType
import kotlin.math.roundToInt
import com.orbit.assistant.browser.ui.WebSitesSection
import com.orbit.assistant.browser.ui.WebSitesState
import com.orbit.assistant.ui.Route
import com.orbit.assistant.ui.MainActivity

// ---------- \u624b\u673a\u64cd\u4f5c ----------

/** \u8bbe\u7f6e › \u7f51\u7ad9\u767b\u5f55\u3002 */
@Composable
fun WebSitesScreen(state: WebSitesState, onBack: () -> Unit) {
    PageScaffold(stringResource(R.string.settings_web_logins), onBack) { WebSitesSection(state, labeled = false) }
}

// ---------- \u9ad8\u7ea7 ----------

/** \u8bbe\u7f6e › \u6587\u4ef6\u4e0e\u8ba1\u7b97\u73af\u5883:\u5141\u8bb8\u811a\u672c\u8054\u7f51\u3001\u7f51\u7edc\u4ee3\u7406\u3001\u5df2\u7528\u7a7a\u95f4(\u6309\u5bf9\u8bdd\u6e05\u7406\u5de5\u4f5c\u533a)\u3001\u91cd\u7f6e\u8fd0\u884c\u73af\u5883\u3002 */
@Composable
fun SandboxScreen(onBack: () -> Unit) {
    PageScaffold(stringResource(R.string.settings_sandbox), onBack) { AdvancedSettings() }
}

/** \u8bbe\u7f6e › \u8bb0\u4f4f\u7684\u64cd\u4f5c\u8def\u7ebf:[count] \u6761,\u53ef\u4ee5\u5168\u90e8\u6e05\u9664(\u5148\u786e\u8ba4);[count] \u4e3a\u7a7a\u8868\u793a\u8fd8\u6ca1\u8bfb\u51fa\u6765\u3002 */
@Composable
fun RoutesScreen(count: Int?, onClear: () -> Unit, onBack: () -> Unit) {
    var confirmClear by remember { mutableStateOf(false) }
    PageScaffold(stringResource(R.string.settings_routes), onBack) {
        GroupCard {
            ListRow(
                OrbitIcons.Route, stringResource(R.string.routes_saved),
                if (count == null) stringResource(R.string.loading) else trPlural(R.plurals.routes_count, count), first = true,
            ) {
                if (count != null && count > 0) Text(
                    stringResource(R.string.routes_clear_all), Modifier.clickable { confirmClear = true }.padding(4.dp),
                    style = OrbitType.Value, color = OrbitTheme.colors.bad,
                )
            }
        }
    }
    if (confirmClear) {
        OrbitDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text(stringResource(R.string.routes_clear_title)) },
            text = { Text(stringResource(R.string.routes_clear_body)) },
            confirmButton = { TextButton({ confirmClear = false; onClear() }) { Text(stringResource(R.string.clear)) } },
            dismissButton = { TextButton({ confirmClear = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

/** \u8bbe\u7f6e › \u6062\u590d\u4e0e\u4fee\u590d:\u624b\u673a\u64cd\u4f5c\u7684\u51e0\u4e2a\u6388\u6743\u5f00\u5173,\u4e0b\u9762\u662f\u517c\u5bb9\u6027\u81ea\u68c0\u7684\u5165\u53e3;[scrollState] \u7531\u5207\u9875\u7684\u4e00\u65b9\u7ed9\u8fdb\u6765,\u4ece\u81ea\u68c0\u56de\u6765\u624d\u505c\u5728\u539f\u6765\u7684\u4f4d\u7f6e\u3002 */
@Composable
fun RecoveryScreen(onBack: () -> Unit, onOpenSelfCheck: () -> Unit = {}, scrollState: ScrollState = rememberScrollState()) {
    val activity = LocalContext.current.mainActivity()
    PageScaffold(stringResource(R.string.settings_recovery), onBack, scrollState = scrollState) {
        if (activity != null) {
            val flags = remember { FeatureFlags.get(activity) }
            RecentsExclusionSection(flags.excludeFromRecents(), activity.recentsExclusion::set)
        }
        RecoverySwitches()
        GroupCard {
            ListRow(
                OrbitIcons.Bug, stringResource(R.string.selfcheck_title), first = true,
                onClick = onOpenSelfCheck,
            ) { RowChevron() }
        }
    }
}

private tailrec fun Context.mainActivity(): MainActivity? = when (this) {
    is MainActivity -> this
    is ContextWrapper -> baseContext.mainActivity()
    else -> null
}

/** \u5916\u89c2\u7684\u5f53\u524d\u8bf4\u6cd5(\u8bbe\u7f6e\u9875\u548c\u8fd9\u4e00\u884c\u90fd\u7528)\u3002 */
fun appearanceLabel(mode: ThemeMode): String = tr(
    when (mode) {
        ThemeMode.System -> R.string.appearance_system
        ThemeMode.Light -> R.string.appearance_light
        ThemeMode.Dark -> R.string.appearance_dark
    },
)

/**
 * \u80cc\u666f\u56fe\u7247\u7684\u8c03\u8282:\u906e\u7f69\u6d53\u5ea6\u3001\u56fe\u7247\u4f4d\u7f6e\u3001\u6a21\u7cca\u3001\u5f3a\u8c03\u8272\u8ddf\u4e0d\u8ddf\u56fe\u7247\u3001\u6362\u56de\u7eaf\u8272\u3002
 * \u9875\u9762\u5e95\u4e0b\u5c31\u662f\u8fd9\u5f20\u56fe,\u62d6\u7684\u65f6\u5019\u5f53\u573a\u770b\u5230\u6548\u679c;\u503c\u53d8\u4e86\u624d\u5199\u8bbe\u7f6e(\u6574\u6570\u767e\u5206\u6bd4\u3001\u4f4d\u7f6e\u6309 5% \u4e00\u6863),\u4e0d\u662f\u6bcf\u4e00\u5e27\u90fd\u5199\u3002
 */
@Composable
internal fun SkinControls(skin: SkinSpec, onChange: (SkinSpec) -> Unit, onClear: () -> Unit) {
    val scrimLabel = stringResource(R.string.skin_scrim)
    ListRow(null, scrimLabel) { RowValue("${skin.scrim}%") }
    Slider(
        value = skin.scrim.toFloat(),
        onValueChange = { v -> v.roundToInt().let { if (it != skin.scrim) onChange(skin.copy(scrim = it)) } },
        valueRange = SkinSpec.MIN_SCRIM.toFloat()..SkinSpec.MAX_SCRIM.toFloat(),
        modifier = Modifier.padding(horizontal = 16.dp).semantics { contentDescription = scrimLabel }.testTag("skin-scrim"),
    )
    val positionLabel = stringResource(R.string.skin_position)
    ListRow(null, positionLabel)
    Slider(
        value = skin.focus,
        onValueChange = { v -> ((v * 20).roundToInt() / 20f).let { if (it != skin.focus) onChange(skin.copy(focus = it)) } },
        valueRange = -1f..1f,
        modifier = Modifier.padding(horizontal = 16.dp).semantics { contentDescription = positionLabel }.testTag("skin-position"),
    )
    ListRow(null, stringResource(R.string.skin_blur))
    SegmentedControl(
        listOf(stringResource(R.string.skin_blur_off), stringResource(R.string.skin_blur_light), stringResource(R.string.skin_blur_strong)),
        selected = skin.blur.ordinal,
        onSelect = { onChange(skin.copy(blur = SkinBlur.entries[it])) },
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
    )
    ListRow(
        null, stringResource(R.string.skin_accent_follow), note = stringResource(R.string.skin_accent_follow_sub),
        onClick = { onChange(skin.copy(accentFromImage = !skin.accentFromImage)) },
    ) {
        OrbitSwitch(skin.accentFromImage, { onChange(skin.copy(accentFromImage = it)) }, Modifier.testTag("skin-accent-follow"))
    }
    ListRow(null, stringResource(R.string.skin_clear), onClick = onClear)
}

fun accentLabel(accent: ThemeAccent): String = tr(
    when (accent) {
        ThemeAccent.Blue -> R.string.accent_blue
        ThemeAccent.Indigo -> R.string.accent_indigo
        ThemeAccent.Purple -> R.string.accent_purple
        ThemeAccent.Pink -> R.string.accent_pink
        ThemeAccent.Teal -> R.string.accent_teal
        ThemeAccent.Graphite -> R.string.accent_graphite
    },
)
