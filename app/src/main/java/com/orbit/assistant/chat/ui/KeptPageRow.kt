package com.orbit.assistant.chat.ui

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
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.orbit.assistant.R
import com.orbit.assistant.cap.web.KeptPage
import com.orbit.assistant.ui.theme.OrbitIcons
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.ui.theme.OrbitType
import com.orbit.assistant.ui.theme.OrbitRadius
import com.orbit.assistant.ui.theme.OrbitShapes
import kotlinx.coroutines.delay

private val RowShape = OrbitShapes.Button

/** \u4e00\u8f6e\u4e0b\u9762\u7559\u9875\u7684\u90a3\u4e00\u884c\u8be5\u600e\u4e48\u663e\u793a:\u8fd8\u5f00\u7740(\u7eff\u8272\u90a3\u4e00\u884c,\u80fd\u5173)\u3001\u5df2\u7ecf\u5173\u4e86(\u4e00\u53e5\u7070\u5b57)\u3001\u6216\u8fd9\u4e00\u8f6e\u6ca1\u7559\u9875\u3002 */
sealed interface KeptRow {
    data class Live(val page: KeptPage) : KeptRow
    data class Closed(val reason: String?) : KeptRow

    companion object {
        /**
         * [ex] \u90a3\u4e00\u8f6e\u4e0b\u9762\u663e\u793a\u4ec0\u4e48:\u6b64\u523b\u7559\u7740\u7684 [live] \u5c31\u662f\u8fd9\u4e00\u8f6e\u7559\u7684,\u662f [Live];\u8fd9\u4e00\u8f6e\u8bb0\u7740\u7559\u8fc7\u9875\u3001\u800c\u5b83\u5df2\u7ecf\u4e0d\u5728\u4e86,\u662f [Closed]
         * (\u6ca1\u8bb0\u4e0b\u539f\u56e0\u7684\u6309 Orbit \u9000\u51fa\u4e86\u8bf4);\u522b\u7684\u4e3a null\u3002
         */
        fun of(ex: Exchange, live: KeptPage?): KeptRow? = when {
            live != null && ex.runId != null && live.runId == ex.runId -> Live(live)
            ex.keptPage != null -> Closed(ex.keptPageClosed)
            else -> null
        }
    }
}

/** \u4e00\u8f6e\u4e0b\u9762\u7559\u9875\u7684\u90a3\u4e00\u884c(\u89c1 [KeptRow])\u3002 */
internal fun LazyListScope.keptPageRow(index: Int, ex: Exchange, live: KeptPage?, onClose: () -> Unit) {
    val row = KeptRow.of(ex, live) ?: return
    item("k$index") {
        when (row) {
            is KeptRow.Live -> KeptLine(row.page, onClose)
            is KeptRow.Closed -> Text(
                KeptPageCopy.closedNote(row.reason), Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, bottom = 10.dp).testTag("kept-closed"),
                style = OrbitType.Hint, color = OrbitTheme.colors.ink3,
            )
        }
    }
}

/** \u7eff\u8272\u90a3\u4e00\u884c:\u300c\u8fd9\u4e00\u9875\u4fdd\u6301\u5728\u540e\u53f0\u8fd0\u884c\u300d,\u4e0b\u9762\u300c\u7ad9\u70b9 · \u8fd8\u5269\u591a\u4e45\u540e\u81ea\u52a8\u5173\u300d,\u53f3\u8fb9\u300c\u5173\u95ed\u300d\u3002\u5269\u4e0b\u7684\u65f6\u95f4\u6bcf\u5206\u949f\u8d70\u4e00\u6b21\u3002 */
@Composable
fun KeptLine(page: KeptPage, onClose: () -> Unit) {
    val c = OrbitTheme.colors
    val now by produceState(System.currentTimeMillis(), page.id) {
        while (true) {
            delay(TICK_MS)
            value = System.currentTimeMillis()
        }
    }
    Row(
        Modifier.fillMaxWidth().padding(bottom = 10.dp).testTag("kept-row").clip(RowShape).background(c.okSoft, RowShape)
            .border(1.dp, c.ok.copy(alpha = 0.25f), RowShape).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(OrbitIcons.Globe, null, Modifier.size(18.dp), tint = c.ok)
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.kept_row_title), style = OrbitType.Label.copy(fontWeight = FontWeight.SemiBold), color = c.ok)
            Text(
                stringResource(R.string.kept_row_detail, page.host, KeptPageCopy.closesIn(page.closesAt - now)),
                style = OrbitType.Hint, color = c.ok, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Box(
            Modifier.testTag("kept-close").clip(OrbitShapes.Tile).background(c.surface)
                .clickable(role = Role.Button, onClick = onClose).padding(horizontal = 10.dp, vertical = 5.dp),
        ) {
            Text(stringResource(R.string.kept_row_close), style = OrbitType.Label.copy(fontWeight = FontWeight.SemiBold), color = c.bad)
        }
    }
}

private const val TICK_MS = 30_000L
