package com.orbit.assistant.browser.ui

import com.orbit.assistant.R
import com.orbit.assistant.i18n.tr
import androidx.compose.foundation.layout.Column
import com.orbit.assistant.ui.components.OrbitDialog
import com.orbit.assistant.ui.components.OrbitNoticeDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.orbit.assistant.cap.web.SiteEntry
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import com.orbit.assistant.i18n.uiLocale
import com.orbit.assistant.ui.components.GroupCard
import com.orbit.assistant.ui.components.GroupLabel
import com.orbit.assistant.ui.components.ListRow
import com.orbit.assistant.ui.components.RowValue
import com.orbit.assistant.ui.components.ValueTone
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.ui.theme.OrbitIcons
import com.orbit.assistant.ui.components.TileTone
import com.orbit.assistant.ui.components.FooterNote
import com.orbit.assistant.memory.ui.Link

/**
 * \u8bbe\u7f6e\u9875\u300c\u7f51\u7ad9\u767b\u5f55\u300d\u4e00\u8282\u7684\u6570\u636e\u4e0e\u64cd\u4f5c\u3002[onOpenLogin] \u4e3a null \u65f6\u4e0d\u63d0\u4f9b\u300c\u6253\u5f00\u767b\u5f55\u300d\u3002
 * [onLogout] \u8fd4\u56de\u8fc7\u671f\u6389\u7684 Cookie \u4e2a\u6570\u3002
 */
class WebSitesState(
    val sites: List<SiteEntry>,
    val onOpenLogin: ((String) -> Unit)?,
    val onLogout: (String) -> Int,
    val onLogoutAll: () -> Unit,
)

val WEB_LOGOUT_PARTIAL: String get() = tr(R.string.web_logout_partial)
val WEB_CHALLENGED_NOTE: String get() = tr(R.string.web_challenged_note)
val WEB_DATA_NOTE: String get() = tr(R.string.web_data_note)

/** \u8bbe\u7f6e\u9875\u7684\u300c\u7f51\u7ad9\u767b\u5f55\u300d:\u5217\u51fa\u5185\u7f6e\u6d4f\u89c8\u5668\u8bbf\u95ee\u8fc7\u7684\u7f51\u7ad9(\u767b\u5f55\u8fc7\u7684\u5728\u524d),\u53ef\u4ee5\u6253\u5f00\u767b\u5f55\u3001\u9000\u51fa\u5355\u4e2a\u7f51\u7ad9\u3001\u5168\u90e8\u9000\u51fa\u3002 */
@Composable
fun WebSitesSection(state: WebSitesState, labeled: Boolean = true) {
    var picked by remember { mutableStateOf<SiteEntry?>(null) }
    var confirmAll by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf<String?>(null) }

    if (labeled) GroupLabel(tr(R.string.settings_web_logins))
    GroupCard {
        if (state.sites.isEmpty()) {
            ListRow(OrbitIcons.Globe, tr(R.string.web_none), subtitle = tr(R.string.web_none_sub), first = true)
        }
        val now = System.currentTimeMillis()
        state.sites.forEachIndexed { i, s ->
            ListRow(
                OrbitIcons.Globe, s.host,
                subtitle = listOfNotNull(
                    tr(R.string.web_signed_in_by_you).takeIf { s.loggedInByUser },
                    tr(R.string.web_challenged).takeIf { s.challenged(now) },
                    tr(R.string.web_last_visit, day(s.lastVisitMs)),
                ).joinToString(" · "),
                first = i == 0,
                onClick = { picked = s },
            ) { RowValue(tr(R.string.web_manage), ValueTone.Link) }
        }
        ListRow(
            OrbitIcons.Close, tr(R.string.web_logout_all_title), titleColor = OrbitTheme.colors.bad, tone = TileTone.Bad,
            onClick = { confirmAll = true },
        )
    }
    FooterNote(WEB_DATA_NOTE)

    picked?.let { s ->
        OrbitDialog(
            onDismissRequest = { picked = null },
            title = { Text(s.host) },
            text = {
                val base = if (s.loggedInByUser) tr(R.string.web_you_signed_in) else tr(R.string.web_orbit_visited)
                Text(if (s.challenged(System.currentTimeMillis())) "$base\n\n$WEB_CHALLENGED_NOTE" else base)
            },
            confirmButton = {
                Column {
                    state.onOpenLogin?.let { open ->
                        TextButton({ picked = null; open(s.host) }) { Text(tr(R.string.web_open_login)) }
                    }
                    val clearing = s.challenged(System.currentTimeMillis())
                    TextButton({
                        picked = null
                        state.onLogout(s.host)
                        notice = if (clearing) tr(R.string.web_cleared, s.host) else tr(R.string.web_signed_out, s.host, WEB_LOGOUT_PARTIAL)
                    }) { Text(if (clearing) tr(R.string.web_clear_site) else tr(R.string.web_sign_out_site), color = OrbitTheme.colors.bad) }
                }
            },
            dismissButton = { TextButton({ picked = null }) { Text(tr(R.string.cancel)) } },
        )
    }

    if (confirmAll) {
        OrbitDialog(
            onDismissRequest = { confirmAll = false },
            title = { Text(tr(R.string.web_logout_all_q)) },
            text = { Text(tr(R.string.web_logout_all_body)) },
            confirmButton = {
                TextButton({ confirmAll = false; state.onLogoutAll(); notice = tr(R.string.web_logged_out_all) }) {
                    Text(tr(R.string.web_logout_all), color = OrbitTheme.colors.bad)
                }
            },
            dismissButton = { TextButton({ confirmAll = false }) { Text(tr(R.string.cancel)) } },
        )
    }

    notice?.let { n ->
        OrbitNoticeDialog(n, onDismiss = { notice = null })
    }
}

private fun day(ms: Long): String = SimpleDateFormat(tr(R.string.date_pattern_md_compact), uiLocale()).format(Date(ms))
