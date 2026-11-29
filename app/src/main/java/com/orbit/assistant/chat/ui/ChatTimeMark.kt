package com.orbit.assistant.chat.ui

import android.content.Context
import android.text.format.DateUtils
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.orbit.assistant.R
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.ui.theme.OrbitType

/** \u9694\u4e86\u4e00\u9635\u7684\u4e24\u8f6e\u4e4b\u95f4,\u5c45\u4e2d\u4e00\u884c\u6d45\u8272\u5c0f\u5b57\u7684\u65f6\u95f4(\u89c1 [timeMarkAt])\u3002 */
@Composable
internal fun TimeMarkLine(ms: Long, key: String) {
    val context = LocalContext.current
    Text(
        chatTime(context, ms),
        Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 10.dp).testTag(key),
        style = OrbitType.Hint, color = OrbitTheme.colors.ink3, textAlign = TextAlign.Center, maxLines = 1,
    )
}

/** \u5bf9\u8bdd\u91cc\u7684\u65f6\u523b:\u4eca\u5929\u7684\u53ea\u7ed9\u65f6\u95f4,\u6628\u5929\u7684\u662f\u300c\u6628\u5929 21:30\u300d,\u66f4\u65e9\u7684\u5e26\u4e0a\u65e5\u671f\u3002 */
internal fun chatTime(context: Context, ms: Long): String =
    if (!DateUtils.isToday(ms) && DateUtils.isToday(ms + DateUtils.DAY_IN_MILLIS)) {
        context.getString(R.string.chat_time_yesterday, DateUtils.formatDateTime(context, ms, DateUtils.FORMAT_SHOW_TIME))
    } else {
        callTime(context, ms)
    }
