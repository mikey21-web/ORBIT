package com.orbit.assistant.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.orbit.assistant.R
import com.orbit.assistant.ui.theme.OrbitIcons
import com.orbit.assistant.ui.theme.OrbitShapes
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.ui.theme.OrbitType

/** \u5907\u63f4\u94fe\u91cc\u7684\u4e00\u9879:[name] \u662f\u6a21\u578b\u540d(\u7b49\u5bbd\u663e\u793a),[detail] \u662f\u5b83\u5c5e\u4e8e\u54ea\u5bb6/\u54ea\u4e2a\u670d\u52a1;[missing] \u4e3a true \u65f6\u53d8\u6de1\u3002 */
data class FallbackChainItem(val name: String, val detail: String = "", val missing: Boolean = false)

/**
 * \u300c\u4e3b\u6a21\u578b ➔ \u5907\u63f4 1 ➔ \u5907\u63f4 2 …\u300d\u8fd9\u5f20\u53ef\u6298\u53e0\u7684\u5361\u7247:\u5bf9\u8bdd\u6a21\u578b\u7684\u5907\u63f4\u94fe\u548c\u8bed\u97f3\u7684\u5907\u63f4\u94fe\u5171\u7528\u3002
 * \u70b9\u4e00\u884c\u6362\u6a21\u578b,\u53f3\u8fb9\u4e0a\u79fb/\u4e0b\u79fb/\u79fb\u9664(\u70b9\u6309\u533a 48dp),\u8bfb\u5c4f\u5728\u884c\u4e0a\u5c31\u6709\u8fd9\u4e09\u4e2a\u52a8\u4f5c;\u79fb\u9664\u5148\u786e\u8ba4\u3002
 * \u6d4b\u8bd5\u6807\u7b7e\u662f `[tagPrefix]-<\u4f4d>`\u3001`-up`\u3001`-down`\u3001`-remove`,\u672b\u5c3e\u7684\u300c\u6dfb\u52a0\u300d\u662f `[tagPrefix]-<\u94fe\u957f>`\u3002
 *
 * @param title \u5361\u7247\u6807\u9898(\u4e00\u822c\u662f `model_fallback_chain_title` \u5957\u4e0a\u89d2\u8272\u540d)\u3002
 * @param removeBody \u786e\u8ba4\u79fb\u9664\u7684\u6b63\u6587,\u53c2\u6570\u662f\u8981\u79fb\u9664\u7684\u6a21\u578b\u540d\u3002
 * @param footer \u5c55\u5f00\u4e14\u6709\u5907\u63f4\u65f6\u5361\u7247\u4e0b\u9762\u7684\u8bf4\u660e\u3002
 */
@Composable
fun FallbackChainCard(
    title: String,
    primary: FallbackChainItem?,
    fallbacks: List<FallbackChainItem>,
    max: Int,
    tagPrefix: String,
    icon: ImageVector,
    removeBody: @Composable (model: String) -> String,
    footer: String,
    onPick: (slot: Int) -> Unit,
    onRemove: (slot: Int) -> Unit,
    onMove: (from: Int, to: Int) -> Unit,
) {
    val hasAny = fallbacks.isNotEmpty()
    var expanded by rememberSaveable(tagPrefix) { mutableStateOf(false) }
    var removingSlot by rememberSaveable(tagPrefix) { mutableStateOf<Int?>(null) }
    val c = OrbitTheme.colors

    GroupCard {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable { expanded = !expanded }
                .testTag("$tagPrefix-header")
                .padding(horizontal = 16.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                Modifier
                    .size(36.dp)
                    .background(if (hasAny) c.accent.copy(alpha = 0.12f) else c.neutralSoft, OrbitShapes.Tile),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription = null, tint = if (hasAny) c.accent else c.ink3, modifier = Modifier.size(18.dp))
            }
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        title,
                        style = OrbitType.BodyStrong,
                        color = c.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (hasAny) {
                        Box(
                            Modifier
                                .background(c.accent.copy(alpha = 0.12f), OrbitShapes.Pill)
                                .padding(horizontal = 7.dp, vertical = 2.dp),
                        ) {
                            Text(
                                stringResource(R.string.model_fallback_active_count, fallbacks.size),
                                style = OrbitType.Micro.copy(fontWeight = FontWeight.SemiBold),
                                color = c.accent,
                                maxLines = 1,
                            )
                        }
                    }
                }
                val previewText = when {
                    expanded -> stringResource(R.string.model_fallback_collapse_hint)
                    hasAny -> {
                        val head = primary?.name?.substringAfterLast('/') ?: stringResource(R.string.model_fallback_primary_badge)
                        (listOf(head) + fallbacks.map { it.name.substringAfterLast('/') }).joinToString(" ➔ ")
                    }
                    else -> stringResource(R.string.model_fallback_empty_preview)
                }
                Text(
                    previewText,
                    Modifier.padding(top = 2.dp),
                    style = OrbitType.Caption,
                    color = c.ink3,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                OrbitIcons.Chevron,
                contentDescription = stringResource(if (expanded) R.string.collapse else R.string.expand),
                tint = c.ink3,
                modifier = Modifier
                    .size(16.dp)
                    .rotate(if (expanded) 90f else 0f),
            )
        }

        if (expanded) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
                    .padding(bottom = 12.dp)
                    .background(c.fill, OrbitShapes.Card)
                    .border(0.5.dp, c.edge, OrbitShapes.Card)
                    .clip(OrbitShapes.Card),
            ) {
                if (primary != null) {
                    ChainRow(
                        number = 1,
                        badge = stringResource(R.string.model_fallback_primary_badge),
                        badgeAccent = true,
                        item = primary,
                        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 11.dp),
                    )
                }

                fallbacks.forEachIndexed { slot, item ->
                    Hairline(start = 14.dp)
                    val canUp = slot > 0
                    val canDown = slot < fallbacks.lastIndex
                    val moveUp = stringResource(R.string.model_fallback_move_up)
                    val moveDown = stringResource(R.string.model_fallback_move_down)
                    val remove = stringResource(R.string.model_fallback_remove_desc)
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { onPick(slot) }
                            // \u8bfb\u5c4f:\u5728\u8fd9\u4e00\u884c\u4e0a\u5c31\u80fd\u4e0a\u79fb\u3001\u4e0b\u79fb\u3001\u79fb\u9664,\u4e0d\u7528\u9010\u4e2a\u627e\u53f3\u8fb9\u7684\u5c0f\u6309\u94ae
                            .semantics {
                                customActions = listOfNotNull(
                                    CustomAccessibilityAction(moveUp) { onMove(slot, slot - 1); true }.takeIf { canUp },
                                    CustomAccessibilityAction(moveDown) { onMove(slot, slot + 1); true }.takeIf { canDown },
                                    CustomAccessibilityAction(remove) { removingSlot = slot; true },
                                )
                            }
                            .testTag("$tagPrefix-$slot")
                            .padding(start = 14.dp, end = 2.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        ChainRow(
                            number = slot + 2,
                            badge = stringResource(R.string.model_fallback_backup_badge, slot + 1),
                            badgeAccent = false,
                            item = item,
                            Modifier.weight(1f).padding(vertical = 7.dp),
                        )
                        Row {
                            // \u53ea\u6709\u4e00\u4e2a\u5907\u63f4\u65f6\u6ca1\u6709\u53ef\u632a\u7684,\u4e0d\u5360\u5730\u65b9
                            if (fallbacks.size > 1) {
                                ChainIconButton(
                                    OrbitIcons.Up, stringResource(R.string.model_fallback_move_up_desc, slot + 1), canUp,
                                    Modifier.testTag("$tagPrefix-$slot-up"),
                                ) { onMove(slot, slot - 1) }
                                ChainIconButton(
                                    OrbitIcons.Down, stringResource(R.string.model_fallback_move_down_desc, slot + 1), canDown,
                                    Modifier.testTag("$tagPrefix-$slot-down"),
                                ) { onMove(slot, slot + 1) }
                            }
                            ChainIconButton(OrbitIcons.Close, remove, true, Modifier.testTag("$tagPrefix-$slot-remove")) {
                                removingSlot = slot
                            }
                        }
                    }
                }

                if (fallbacks.size < max) {
                    Hairline(start = 14.dp)
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { onPick(fallbacks.size) }
                            .testTag("$tagPrefix-${fallbacks.size}")
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            Modifier
                                .size(28.dp)
                                .background(c.accent.copy(alpha = 0.08f), OrbitShapes.Tile),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(OrbitIcons.Plus, contentDescription = null, tint = c.accent, modifier = Modifier.size(15.dp))
                        }
                        Text(
                            if (fallbacks.isEmpty()) stringResource(R.string.model_fallback_add_first)
                            else stringResource(R.string.model_fallback_add_another, fallbacks.size + 1, max),
                            style = OrbitType.BodyStrong,
                            color = c.accent,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }

    val pendingRemoveSlot = removingSlot
    if (pendingRemoveSlot != null && pendingRemoveSlot in fallbacks.indices) {
        OrbitDialog(
            onDismissRequest = { removingSlot = null },
            title = { Text(stringResource(R.string.model_fallback_remove_title)) },
            text = { Text(removeBody(fallbacks[pendingRemoveSlot].name)) },
            confirmButton = {
                TextButton(onClick = {
                    removingSlot = null
                    onRemove(pendingRemoveSlot)
                }) {
                    Text(stringResource(R.string.model_fallback_remove_confirm), color = c.bad)
                }
            },
            dismissButton = {
                TextButton(onClick = { removingSlot = null }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }

    if (hasAny && expanded) FooterNote(footer)
}

/** \u4e00\u884c\u7684\u5de6\u534a\u8fb9:\u5e8f\u53f7\u65b9\u5757 + \u300c\u4e3b\u6a21\u578b/\u5907\u63f4 #n\u300d+ \u6a21\u578b\u540d + \u6765\u6e90\u3002 */
@Composable
private fun ChainRow(number: Int, badge: String, badgeAccent: Boolean, item: FallbackChainItem, modifier: Modifier) {
    val c = OrbitTheme.colors
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(
            Modifier
                .size(28.dp)
                .background(if (badgeAccent) c.accent.copy(alpha = 0.14f) else c.surface, OrbitShapes.Tile),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                "$number",
                style = OrbitType.Caption.copy(fontWeight = FontWeight.Bold),
                color = if (badgeAccent) c.accent else c.ink2,
            )
        }
        Column(Modifier.weight(1f)) {
            Text(badge, style = OrbitType.Hint, color = if (badgeAccent) c.accent else c.ink3, maxLines = 1)
            Text(
                item.name,
                Modifier.padding(top = 1.dp),
                style = OrbitType.BodyStrong,
                fontFamily = FontFamily.Monospace,
                color = if (item.missing) c.ink3 else c.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (item.detail.isNotEmpty()) {
                Text(
                    item.detail,
                    Modifier.padding(top = 1.dp),
                    style = OrbitType.Caption,
                    color = c.ink2,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** \u5907\u63f4\u4e00\u884c\u53f3\u8fb9\u7684\u56fe\u6807\u6309\u94ae:\u70b9\u6309\u533a\u57df 48dp,\u56fe\u6807 16dp;\u4e0d\u80fd\u7528\u65f6\u53d8\u6de1\u3001\u4e0d\u53ef\u70b9\u3002 */
@Composable
private fun ChainIconButton(
    icon: ImageVector,
    description: String,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val c = OrbitTheme.colors
    Box(
        modifier
            .size(48.dp)
            .clip(OrbitShapes.Pill)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = description,
            tint = if (enabled) c.ink3 else c.ink3.copy(alpha = 0.35f),
            modifier = Modifier.size(16.dp),
        )
    }
}
