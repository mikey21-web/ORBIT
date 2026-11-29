package com.orbit.assistant.about.ui

import androidx.compose.foundation.layout.RowScope
import androidx.compose.ui.res.stringResource
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.orbit.assistant.R
import com.orbit.assistant.about.CheckStatus
import com.orbit.assistant.about.OrbitLinks
import com.orbit.assistant.about.ReleaseInfo
import com.orbit.assistant.about.UpdateState
import com.orbit.assistant.ui.components.ButtonKind
import com.orbit.assistant.ui.components.GroupCard
import com.orbit.assistant.ui.components.ListRow
import com.orbit.assistant.ui.components.OrbitWordmark
import com.orbit.assistant.ui.components.OrbitSwitch
import com.orbit.assistant.ui.components.OrbitButton
import com.orbit.assistant.ui.components.PageScaffold
import com.orbit.assistant.ui.components.RowChevron
import com.orbit.assistant.ui.components.RowValue
import com.orbit.assistant.ui.components.ValueTone
import com.orbit.assistant.ui.theme.OrbitIcons
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.ui.theme.OrbitType
import com.orbit.assistant.ui.theme.OrbitRadius
import com.orbit.assistant.ui.theme.OrbitShapes
import com.orbit.assistant.memory.ui.Link
import com.orbit.assistant.ui.DiagnosticsSheet
import com.orbit.assistant.ui.MarkdownText

/** \u5173\u4e8e\u9875\u4e0a\u70b9\u5f00\u7684\u5e95\u90e8\u9762\u677f\u3002 */
private enum class AboutSheet { Update, Changelog, Feedback, Diagnostics }

/**
 * \u5173\u4e8e Orbit:\u9876\u4e0a\u56fe\u6807\u3001\u540d\u5b57\u3001\u4e00\u53e5\u8bdd\u4ecb\u7ecd\u3001\u7248\u672c(Beta \u6807\u8bb0\u3001\u6784\u5efa\u7f16\u53f7);\u4e0b\u9762\u662f\u68c0\u67e5\u66f4\u65b0\u4e0e\u66f4\u65b0\u8bb0\u5f55\u3001
 * \u53cd\u9988\u95ee\u9898\u3001\u5f00\u6e90\u4ed3\u5e93\u4e0e\u4f7f\u7528\u8bf4\u660e;\u4e00\u6bb5\u6570\u636e\u8bf4\u660e;\u6700\u5e95\u4e0b\u8bb8\u53ef\u8bc1\u4e0e\u4f5c\u8005\u3002
 * \u5916\u90e8\u94fe\u63a5\u90fd\u4ea4\u7ed9 [onOpenUrl](\u7cfb\u7edf\u6d4f\u89c8\u5668);\u624b\u52a8\u68c0\u67e5\u7684\u7ed3\u679c\u5230\u4e86([UpdateState.manualRounds] \u53d8\u4e86)\u624d\u63d0\u793a\u3002
 * [diagnostics] \u5199\u51fa\u8bca\u65ad\u4fe1\u606f(\u53cd\u9988\u9762\u677f\u91cc\u300c\u590d\u5236\u8bca\u65ad\u4fe1\u606f\u300d\u70b9\u5f00\u9884\u89c8\u65f6\u5728\u540e\u53f0\u7ebf\u7a0b\u8c03)\u3002
 */
@Composable
fun AboutScreen(
    versionName: String,
    build: String,
    beta: Boolean,
    update: UpdateState,
    issueUrl: String,
    onCheck: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onBack: () -> Unit,
    diagnostics: () -> String = { "" },
    autoUpdate: Boolean = false,
    onAutoUpdate: (Boolean) -> Unit = {},
    mirrorEnabled: Boolean = false,
    mirrorCount: Int = 0,
    onMirrorEnabled: (Boolean) -> Unit = {},
    onOpenMirrors: () -> Unit = {},
) {
    val c = OrbitTheme.colors
    val context = LocalContext.current
    var sheet by rememberSaveable { mutableStateOf<AboutSheet?>(null) }
    // \u70b9\u4e86\u300c\u68c0\u67e5\u66f4\u65b0\u300d\u540e\u7b49\u8fd9\u4e00\u8f6e\u7ed3\u679c:\u6709\u65b0\u7248\u76f4\u63a5\u5f39\u51fa\u8bf4\u660e,\u6ca1\u6709\u5c31\u63d0\u793a\u4e00\u53e5
    var waitingRound by remember { mutableIntStateOf(-1) }
    LaunchedEffect(update.manualRounds) {
        if (waitingRound >= 0 && update.manualRounds > waitingRound) {
            waitingRound = -1
            when {
                update.update != null -> sheet = AboutSheet.Update
                update.status == CheckStatus.Failed ->
                    Toast.makeText(context, AboutCopy.OFFLINE_TOAST, Toast.LENGTH_SHORT).show()
                else -> Toast.makeText(context, AboutCopy.UP_TO_DATE_TOAST, Toast.LENGTH_SHORT).show()
            }
        }
    }
    PageScaffold(AboutCopy.TITLE, onBack) {
        Hero(versionName, build, beta)

        GroupCard {
            val v = AboutCopy.checkValue(update)
            ListRow(
                OrbitIcons.Refresh, AboutCopy.CHECK, if (update.hasUpdate) AboutCopy.CHECK_SUB_NEW else AboutCopy.CHECK_SUB, first = true,
                onClick = {
                    if (update.hasUpdate) sheet = AboutSheet.Update
                    else if (update.status != CheckStatus.Checking) {
                        waitingRound = update.manualRounds
                        onCheck()
                    }
                },
            ) {
                TrailingValue(v)
                RowChevron()
            }
            ListRow(
                OrbitIcons.Refresh,
                stringResource(R.string.about_auto_update),
                note = stringResource(R.string.about_auto_update_detail),
            ) {
                OrbitSwitch(autoUpdate, onAutoUpdate, Modifier.testTag("auto-update-switch"))
            }
            ListRow(
                OrbitIcons.Link,
                stringResource(R.string.about_mirror_download),
                note = stringResource(R.string.about_mirror_download_detail),
            ) {
                OrbitSwitch(mirrorEnabled, onMirrorEnabled, Modifier.testTag("mirror-download-switch"))
            }
            ListRow(
                OrbitIcons.Shield,
                stringResource(R.string.about_mirror_sources),
                onClick = onOpenMirrors,
            ) {
                RowValue(stringResource(R.string.about_mirrors_count, mirrorCount))
                RowChevron()
            }
            ListRow(OrbitIcons.Lines, AboutCopy.CHANGELOG, onClick = { sheet = AboutSheet.Changelog }) { RowChevron() }
        }
        GroupCard {
            ListRow(OrbitIcons.Bug, AboutCopy.FEEDBACK, onClick = { sheet = AboutSheet.Feedback }) { RowChevron() }
        }
        GroupCard {
            ListRow(OrbitIcons.Code, AboutCopy.REPO, first = true, onClick = { onOpenUrl(OrbitLinks.REPO) }) { RowChevron() }
            ListRow(OrbitIcons.Book, AboutCopy.GUIDE, onClick = { onOpenUrl(OrbitLinks.README) }) { RowChevron() }
        }

        Row(
            Modifier.fillMaxWidth().padding(top = 2.dp).background(c.okSoft, OrbitShapes.Button).padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(OrbitIcons.Shield, null, Modifier.padding(top = 1.dp).size(18.dp), tint = c.ok)
            Text(AboutCopy.DATA_NOTE, style = OrbitType.Caption, color = c.ink2)
        }

    }

    val close = { sheet = null }
    when (sheet) {
        AboutSheet.Update -> update.update?.let { r ->
            UpdateSheet(r, versionName, beta, onOpenUrl = { close(); onOpenUrl(it) }, onDismiss = close)
        }
        AboutSheet.Changelog -> ChangelogSheet(update.latest, onOpenAll = { close(); onOpenUrl(OrbitLinks.RELEASES) }, onDismiss = close)
        AboutSheet.Feedback -> FeedbackSheet(
            onGitHub = { close(); onOpenUrl(issueUrl) },
            onDiagnostics = { sheet = AboutSheet.Diagnostics },
            onDismiss = close,
        )
        AboutSheet.Diagnostics -> DiagnosticsSheet(diagnostics, onDismiss = close)
        null -> Unit
    }
}

@Composable
private fun Hero(versionName: String, build: String, beta: Boolean) {
    val c = OrbitTheme.colors
    Column(
        Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        OrbitWordmark(width = 210.dp, tint = c.ink)
        Text(AboutCopy.TAGLINE, Modifier.padding(top = 4.dp), style = OrbitType.Caption, color = c.ink2, textAlign = TextAlign.Center)
        Row(Modifier.padding(top = 10.dp).testTag("about-version"), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(AboutCopy.version(versionName), style = OrbitType.Hint, color = c.ink3)
            if (beta) {
                Text(
                    AboutCopy.BETA, Modifier.background(c.accentSoft, OrbitShapes.Tile).padding(horizontal = 7.dp, vertical = 1.dp),
                    style = OrbitType.Hint, fontWeight = FontWeight.SemiBold, color = c.accent,
                )
            }
            Text("· ${AboutCopy.buildLabel(build)}", style = OrbitType.Hint, color = c.ink3)
        }
    }
}

/** \u884c\u5c3e\u7684\u503c:\u8f6c\u5708\u3001\u7ea2\u70b9\u52a0\u6587\u5b57,\u6216\u4e00\u6bb5\u666e\u901a\u7684\u503c\u3002 */
@Composable
internal fun RowScope.TrailingValue(v: AboutCopy.CheckValue) {
    if (v.spinner) {
        CircularProgressIndicator(Modifier.size(16.dp).testTag("update-spinner"), color = OrbitTheme.colors.accent, strokeWidth = 2.dp)
        return
    }
    if (v.dot) UpdateDot()
    v.text?.let { RowValue(it, if (v.highlight) ValueTone.Link else ValueTone.Plain) }
}

/** \u6709\u65b0\u7248\u672c\u65f6\u7684\u5c0f\u7ea2\u70b9\u3002 */
@Composable
internal fun UpdateDot(modifier: Modifier = Modifier) {
    Box(modifier.size(8.dp).background(OrbitTheme.colors.bad, CircleShape).testTag("update-dot"))
}


// ---------- \u5e95\u90e8\u9762\u677f ----------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AboutSheetFrame(title: String, sub: String?, tag: String, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val c = OrbitTheme.colors
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = c.surface,
        shape = OrbitShapes.SheetTop,
    ) {
        // \u9762\u677f\u5185\u5bb9\u592a\u9ad8(\u77ee\u5c4f\u3001\u5927\u5b57\u53f7)\u65f6\u6574\u4f53\u80fd\u6eda,\u5e95\u4e0b\u7684\u6309\u94ae\u603b\u591f\u5f97\u7740
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding()
                .padding(start = 16.dp, end = 16.dp, bottom = 16.dp).testTag(tag),
        ) {
            Text(title, style = OrbitType.Title, color = c.ink)
            sub?.let { Text(it, Modifier.padding(top = 2.dp), style = OrbitType.Caption, color = c.ink3) }
            content()
        }
    }
}

/** \u66f4\u65b0\u8bf4\u660e(Markdown),\u6d45\u5e95\u3001\u592a\u957f\u65f6\u5728\u6846\u91cc\u6eda\u3002 */
@Composable
private fun NotesBox(notes: String) {
    val c = OrbitTheme.colors
    Box(
        Modifier.padding(top = 12.dp).fillMaxWidth().heightIn(max = 280.dp)
            .background(c.fill, OrbitShapes.Chip).verticalScroll(rememberScrollState()).padding(12.dp),
    ) {
        MarkdownText(notes, OrbitType.Caption.copy(color = c.ink2))
    }
}

@Composable
internal fun UpdateSheet(r: ReleaseInfo, current: String, beta: Boolean, onOpenUrl: (String) -> Unit, onDismiss: () -> Unit) {
    AboutSheetFrame(AboutCopy.updateTitle(r.version), AboutCopy.updateSub(current, beta, r.date), "update-sheet", onDismiss) {
        if (r.notes.isNotBlank()) NotesBox(r.notes)
        if (r.apkUrl != null) UpdateDownloadControls(r)
        else OrbitButton(AboutCopy.UPDATE_DOWNLOAD, { onOpenUrl(r.pageUrl) }, Modifier.fillMaxWidth().padding(top = 14.dp))
        Text(
            AboutCopy.UPDATE_LATER,
            Modifier.fillMaxWidth().padding(top = 8.dp).clip(OrbitShapes.Tile).clickable(onClick = onDismiss).padding(vertical = 10.dp),
            style = OrbitType.Caption, color = OrbitTheme.colors.ink3, textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun ChangelogSheet(latest: ReleaseInfo?, onOpenAll: () -> Unit, onDismiss: () -> Unit) {
    val c = OrbitTheme.colors
    AboutSheetFrame(AboutCopy.CHANGELOG, null, "changelog-sheet", onDismiss) {
        if (latest == null) {
            Text(AboutCopy.CHANGELOG_EMPTY, Modifier.padding(top = 10.dp), style = OrbitType.Caption, color = c.ink3)
        } else {
            Text(
                latest.version + (latest.date?.let { " · $it" } ?: ""), Modifier.padding(top = 10.dp),
                style = OrbitType.Label, color = c.ink,
            )
            if (latest.notes.isNotBlank()) NotesBox(latest.notes)
        }
        OrbitButton(AboutCopy.CHANGELOG_ALL, onOpenAll, Modifier.fillMaxWidth().padding(top = 14.dp), kind = ButtonKind.Tonal)
    }
}

@Composable
private fun FeedbackSheet(onGitHub: () -> Unit, onDiagnostics: () -> Unit, onDismiss: () -> Unit) {
    AboutSheetFrame(AboutCopy.FEEDBACK, AboutCopy.FEEDBACK_SHEET_SUB, "feedback-sheet", onDismiss) {
        Column(Modifier.padding(top = 6.dp)) {
            FeedbackOption(OrbitIcons.Code, AboutCopy.FEEDBACK_GITHUB, AboutCopy.FEEDBACK_GITHUB_SUB, first = true, onGitHub)
            FeedbackOption(OrbitIcons.Copy, AboutCopy.DIAGNOSTICS, AboutCopy.DIAGNOSTICS_SUB, first = false, onDiagnostics)
        }
    }
}

@Composable
private fun FeedbackOption(icon: ImageVector, title: String, sub: String, first: Boolean, onClick: () -> Unit) {
    Box(Modifier.testTag("feedback-option")) {
        ListRow(icon, title, sub, first = first, onClick = onClick)
    }
}

