package com.orbit.assistant.chat.ui

import android.content.Context
import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.orbit.assistant.R
import com.orbit.assistant.chat.ConversationCall
import com.orbit.assistant.ui.theme.OrbitIcons
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.ui.theme.OrbitType

/** \u628a [marks] \u753b\u6210\u5217\u8868\u91cc\u7684\u51e0\u884c;[highlightKey] \u662f\u4ece\u901a\u8bdd\u8bb0\u5f55\u8df3\u8fc7\u6765\u65f6\u8981\u4eae\u4e00\u4e0b\u7684\u90a3\u884c\u3002 */
internal fun LazyListScope.callMarkRows(marks: List<CallMark>, highlightKey: String?, reduceMotion: Boolean) {
    marks.forEach { mark ->
        item(mark.key) { CallMarkLine(mark, highlightKey == mark.key, reduceMotion) }
    }
}

/** \u4e00\u884c\u6d45\u8272\u5c0f\u5b57,\u5c45\u4e2d:\u542c\u7b52 + \u300c\u8bed\u97f3\u901a\u8bdd · 9:41\u300d/\u300c\u901a\u8bdd\u7ed3\u675f · 3:12\u300d/\u300c\u8bed\u97f3\u901a\u8bdd · 0:05 · \u6ca1\u6709\u8bf4\u8bdd\u300d\u3002 */
@Composable
private fun CallMarkLine(mark: CallMark, highlighted: Boolean, reduceMotion: Boolean) {
    val c = OrbitTheme.colors
    val context = LocalContext.current
    val call = mark.call
    val duration = ChatCopy.clock(call.durationMs ?: 0L)
    val text = when (mark) {
        is CallMark.Start -> stringResource(R.string.voicecall_log_start, callTime(context, call.startMs))
        is CallMark.End ->
            if (call.endReason == ConversationCall.END_IDLE) stringResource(R.string.voicecall_log_end_idle, duration)
            else stringResource(R.string.voicecall_log_end, duration)
        is CallMark.Silent -> stringResource(R.string.voicecall_log_silent, duration)
    }
    JumpHighlight(highlighted, reduceMotion) {
        Row(
            Modifier.fillMaxWidth().padding(vertical = 10.dp).testTag(mark.key),
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(OrbitIcons.Handset, null, Modifier.size(13.dp), tint = c.ink3)
            Text(text, style = OrbitType.Hint, color = c.ink3, maxLines = 1)
        }
    }
}

/** \u901a\u8bdd\u63a5\u901a\u7684\u65f6\u523b:\u4eca\u5929\u7684\u53ea\u7ed9\u65f6\u95f4,\u66f4\u65e9\u7684\u5e26\u4e0a\u65e5\u671f\u3002 */
internal fun callTime(context: Context, ms: Long): String {
    val flags = DateUtils.FORMAT_SHOW_TIME or
        if (DateUtils.isToday(ms)) 0 else DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH
    return DateUtils.formatDateTime(context, ms, flags)
}
