package com.orbit.assistant.chat.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.orbit.assistant.R
import com.orbit.assistant.ui.theme.OrbitIcons
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.ui.theme.OrbitType

/** \u4fa7\u680f\u9876\u90e8\u7684\u4e09\u9879\u4e3b\u8981\u80fd\u529b:\u6d4f\u89c8\u5668\u3001\u6559 Orbit\u3001AI \u7535\u8bdd,\u4e00\u6392\u4e09\u5757\u7b49\u5bbd\u3002 */
@Composable
internal fun DrawerShortcuts(onBrowser: () -> Unit, onTeach: () -> Unit, onCalls: () -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Shortcut(OrbitIcons.Globe, stringResource(R.string.drawer_browser), "drawer-browser", onBrowser, Modifier.weight(1f))
        Shortcut(OrbitIcons.Hand, stringResource(R.string.teach_title), "drawer-teach", onTeach, Modifier.weight(1f))
        Shortcut(OrbitIcons.Handset, stringResource(R.string.drawer_calls), "drawer-calls", onCalls, Modifier.weight(1f))
    }
}

private val ShortcutShape = RoundedCornerShape(14.dp)

/** \u4e00\u5f20\u6d45\u7070\u5c0f\u5361:\u56fe\u6807\u5728\u4e0a\u3001\u6587\u5b57\u5728\u4e0b,\u90fd\u9760\u5de6\u3002 */
@Composable
private fun Shortcut(icon: ImageVector, label: String, tag: String, onClick: () -> Unit, modifier: Modifier) {
    val c = OrbitTheme.colors
    Column(
        modifier.height(70.dp).clip(ShortcutShape).background(c.fill)
            .clickable(role = Role.Button, onClick = onClick).testTag(tag)
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Icon(icon, null, Modifier.size(21.dp), tint = c.ink)
        Text(label, style = OrbitType.Hint, color = c.ink, maxLines = 1)
    }
}

/** \u5e95\u90e8\u7684\u8bbe\u7f6e:\u6d45\u7070\u5706\u5e95\u7684\u9f7f\u8f6e + \u6587\u5b57\u3002 */
@Composable
internal fun SettingsEntry(onClick: () -> Unit) {
    val c = OrbitTheme.colors
    Row(
        Modifier.height(46.dp).clip(ShortcutShape).clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 6.dp).testTag("drawer-settings"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(Modifier.size(32.dp).clip(CircleShape).background(c.fill), contentAlignment = Alignment.Center) {
            Icon(OrbitIcons.Gear, null, Modifier.size(18.dp), tint = c.ink)
        }
        Text(stringResource(R.string.settings_title), style = OrbitType.Body, color = c.ink)
    }
}
