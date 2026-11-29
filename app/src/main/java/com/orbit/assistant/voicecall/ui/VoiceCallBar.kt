package com.orbit.assistant.voicecall.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.orbit.assistant.R
import com.orbit.assistant.chat.ui.ChatCopy
import com.orbit.assistant.ui.theme.OrbitIcons
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.ui.theme.OrbitType
import com.orbit.assistant.voicecall.VoiceCallState

/** \u8fd8\u6ca1\u7ed3\u675f\u7684\u90a3\u4e00\u901a(\u5728\u901a\u3001\u5728\u8fde\u3001\u51fa\u9519\u7b49\u91cd\u8bd5);\u6ca1\u6709\u6216\u5df2\u7ecf\u6302\u4e86\u4e3a null\u3002\u8ddf\u7740\u4f1a\u8bdd\u72b6\u6001\u53d8\u3002 */
@Composable
fun VoiceCallController.liveCall(): VoiceCallHolder? {
    val call = (stage as? VoiceCallStage.InCall)?.call ?: return null
    val state by call.session.state.collectAsState()
    return call.takeIf { state !is VoiceCallState.Ended }
}

/**
 * \u901a\u8bdd\u9875\u4e0d\u5728\u6700\u4e0a\u9762\u65f6,\u6240\u6709\u9875\u9762\u9876\u4e0a\u7684\u4e00\u6761\u7eff\u6761:\u300c\u901a\u8bdd\u4e2d · \u56de\u5230\u901a\u8bdd\u300d\u548c\u8ba1\u65f6,\u70b9\u4e86\u56de\u5230\u901a\u8bdd\u9875\u3002
 * \u5b83\u5360\u4e86\u72b6\u6001\u680f\u90a3\u4e00\u5757,\u4e0b\u9762\u7684\u9875\u9762\u4ece\u5b83\u4e0b\u9762\u5f00\u59cb\u3002
 */
@Composable
fun VoiceCallBar(call: VoiceCallHolder, onClick: () -> Unit) {
    val c = OrbitTheme.colors
    val state by call.session.state.collectAsState()
    val startedAt = (state as? VoiceCallState.Active)?.startedAt
    val clock by produceState("", startedAt) {
        if (startedAt == null) return@produceState
        while (true) {
            value = ChatCopy.clock(System.currentTimeMillis() - startedAt)
            kotlinx.coroutines.delay(500)
        }
    }
    Row(
        Modifier.fillMaxWidth().background(c.ok).clickable(role = Role.Button, onClick = onClick)
            .statusBarsPadding().height(36.dp).padding(horizontal = 16.dp).testTag("voicecall-bar"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Icon(OrbitIcons.Handset, null, Modifier.size(15.dp), tint = Color.White)
        Spacer(Modifier.width(8.dp))
        Text(stringResource(R.string.voicecall_bar), style = OrbitType.Label, color = Color.White, maxLines = 1)
        if (clock.isNotEmpty()) {
            Spacer(Modifier.width(8.dp))
            Text(clock, style = OrbitType.Label, color = Color.White.copy(alpha = 0.85f), maxLines = 1)
        }
    }
}
