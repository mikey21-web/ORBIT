package com.orbit.assistant.settings.ui.models

import com.orbit.assistant.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.orbit.assistant.settings.Provider
import com.orbit.assistant.settings.ProviderStore
import com.orbit.assistant.ui.components.Hairline
import com.orbit.assistant.ui.components.PageBackground
import com.orbit.assistant.ui.components.RowChevron
import com.orbit.assistant.ui.components.TopBar
import com.orbit.assistant.ui.theme.OrbitIcons
import com.orbit.assistant.ui.theme.OrbitShapes
import com.orbit.assistant.ui.theme.OrbitSize
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.ui.theme.OrbitType

/** \u8bbe\u7f6e › \u6a21\u578b:\u548c\u4e0a\u624b\u65f6\u7684\u914d\u7f6e\u6a21\u578b\u662f\u540c\u4e00\u9875([ModelSetupScreen]),\u4e0d\u5728\u5f15\u5bfc\u6d41\u7a0b\u91cc\u3002 */
@Composable
fun ModelsScreen(
    store: ProviderStore, onBack: () -> Unit,
    onOpenSpeech: (() -> Unit)? = null,
    onOpenVoice: (() -> Unit)? = null,
    onOpenImage: (() -> Unit)? = null,
    onOpenVideo: (() -> Unit)? = null,
    onOpenUsage: (() -> Unit)? = null,
    onOpenVoiceCatalog: (() -> Unit)? = null,
    onOpenCallMode: (() -> Unit)? = null,
) {
    ModelSetupScreen(store, onboarding = false, onBack = onBack, onDone = onBack, onOpenSpeech = onOpenSpeech, onOpenVoice = onOpenVoice, onOpenImage = onOpenImage, onOpenVideo = onOpenVideo, onOpenUsage = onOpenUsage, onOpenVoiceCatalog = onOpenVoiceCatalog, onOpenCallMode = onOpenCallMode)
}

/** \u5b50\u9875\u9762\u5171\u7528\u7684\u9aa8\u67b6:\u9876\u680f + \u53ef\u6eda\u52a8\u5185\u5bb9\u3002 */
@Composable
internal fun Page(title: String, onBack: () -> Unit, content: @Composable () -> Unit) {
    val scrollState = rememberSaveable(saver = androidx.compose.foundation.ScrollState.Saver) {
        androidx.compose.foundation.ScrollState(0)
    }
    PageBackground {
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.navigationBars).windowInsetsPadding(WindowInsets.ime)) {
            TopBar(title, OrbitIcons.Back, onBack, stringResource(R.string.back))
            Column(Modifier.weight(1f).verticalScroll(scrollState).padding(start = 16.dp, end = 16.dp, bottom = 24.dp)) {
                content()
            }
        }
    }
}

/** \u7528\u9014\u5361:\u5927\u56fe\u6807\u5757\u3001\u300c\u540d\u5b57 · \u505a\u4ec0\u4e48\u300d\u3001\u9009\u4e86\u4ec0\u4e48(\u6a21\u578b\u540d\u7528\u7b49\u5bbd\u5b57)\u3001\u8bf4\u660e\u3002 */
@Composable
internal fun RoleCard(icon: ImageVector, label: String, line: ModelsCopy.RoleLine, first: Boolean = false, tag: String, onClick: () -> Unit) {
    val c = OrbitTheme.colors
    Column {
        if (!first) Hairline(start = 0.dp)
        Row(
            Modifier.fillMaxWidth().clickable(onClick = onClick).testTag(tag).padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(Modifier.size(40.dp).background(c.neutralSoft, RoleTileShape), contentAlignment = Alignment.Center) {
                Icon(icon, null, Modifier.size(21.dp), tint = c.ink)
            }
            Column(Modifier.weight(1f)) {
                Text(label, style = OrbitType.Hint, color = c.ink3)
                Text(
                    line.title, Modifier.padding(top = 1.dp), style = OrbitType.BodyStrong,
                    fontFamily = if (line.isModel) FontFamily.Monospace else null, color = if (line.unset) c.ink3 else c.ink,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                if (line.subtitle.isNotEmpty()) {
                    Text(
                        line.subtitle, Modifier.padding(top = 1.dp), style = OrbitType.Caption,
                        color = if (line.subtitleOk) c.ok else c.ink2, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            RowChevron()
        }
    }
}

private val RoleTileShape = OrbitShapes.Chip

/** \u670d\u52a1\u5546\u4e00\u884c:\u5de6\u8fb9\u662f\u540d\u5b57\u9996\u5b57\u7684\u56fe\u6807\u5757;[warning] \u662f\u8981\u63d0\u9192\u7684\u4e00\u53e5(\u7528\u63d0\u9192\u8272\u53e6\u8d77\u4e00\u884c)\u3002 */
@Composable
internal fun ProviderRow(p: Provider, line: String, first: Boolean, warning: String? = null, onClick: () -> Unit) {
    val c = OrbitTheme.colors
    val shownName = ModelsCopy.providerName(p)
    Column {
        if (!first) Hairline()
        Row(
            Modifier.fillMaxWidth().clickable(onClick = onClick).testTag("provider-${p.name}").padding(horizontal = 16.dp).padding(vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(Modifier.size(OrbitSize.Tile).background(c.neutralSoft, OrbitShapes.Tile), contentAlignment = Alignment.Center) {
                Text(shownName.take(1).uppercase(), style = OrbitType.Caption.copy(fontWeight = FontWeight.Bold), color = c.ink)
            }
            Column(Modifier.weight(1f)) {
                Text(shownName, style = OrbitType.Body, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val poolCount = com.orbit.assistant.core.model.KeyPoolManager.shared.keyCount(p.id)
                Text(KeyPoolCopy.providerLine(line, poolCount), Modifier.padding(top = 2.dp), style = OrbitType.Caption, color = if (poolCount > 1) c.ok else c.ink3)
                warning?.let { Text(it, Modifier.padding(top = 2.dp).testTag("provider-warning-${p.name}"), style = OrbitType.Caption, color = c.warn) }
            }
            RowChevron()
        }
    }
}

// ---------- \u9009\u67d0\u4e2a\u7528\u9014\u7528\u54ea\u4e2a\u6a21\u578b ----------
