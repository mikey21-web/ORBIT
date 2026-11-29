package com.orbit.assistant.chat.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.orbit.assistant.R
import com.orbit.assistant.ui.components.BarIconButton
import com.orbit.assistant.ui.components.TopBar
import com.orbit.assistant.ui.theme.OrbitIcons
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.ui.theme.OrbitType

internal val LocalOperationScreenDocked = staticCompositionLocalOf { false }

/** \u5b9e\u65f6\u64cd\u4f5c\u753b\u9762\u4e0e\u4f1a\u8bdd\u5217\u8868\u5171\u7528\u5de6\u4fa7\u533a\u57df\uff1b\u8fd0\u884c\u4e2d\u7684\u753b\u9762\u7531\u8c03\u7528\u65b9\u63d0\u4f9b\u89e6\u63a7\u4e0e\u63a5\u7ba1\u6309\u94ae\u3002 */
@Composable
internal fun OperationScreenPane(frame: Bitmap?, mode: PipMode, onConversations: () -> Unit, onClose: () -> Unit,
    modifier: Modifier = Modifier, imageModifier: Modifier = Modifier, controls: (@Composable () -> Unit)? = null,
    titleModifier: Modifier = Modifier, statusText: String? = null, onViewport: (Int, Int) -> Unit = { _, _ -> }) {
    val colors = OrbitTheme.colors
    val status = when (mode) {
        PipMode.Running -> R.string.task_running
        PipMode.NeedsYou -> R.string.screens_needs_you
        PipMode.Done -> R.string.task_done
    }
    Column(modifier.fillMaxSize().background(colors.bg).imePadding().testTag("operation-screen-pane")) {
        TopBar(
            stringResource(R.string.pip_screen),
            left = OrbitIcons.Menu, leftLabel = stringResource(R.string.chat_menu), onLeft = onConversations,
            subtitle = statusText ?: stringResource(status),
            titleModifier = titleModifier,
            subtitleColor = if (mode == PipMode.NeedsYou) colors.warn else colors.ok,
            right = {
                BarIconButton(OrbitIcons.EyeOff, stringResource(R.string.screens_hide_preview), onClose)
            },
        )
        Box(Modifier.weight(1f).fillMaxSize().padding(4.dp).onSizeChanged { onViewport(it.width, it.height) }.testTag("operation-screen-viewport"), contentAlignment = Alignment.Center) {
            if (frame != null) {
                val image = remember(frame) { frame.asImageBitmap() }
                Image(image, stringResource(R.string.pip_screen), Modifier.fillMaxSize().then(imageModifier).testTag("operation-screen-frame"),
                    contentScale = ContentScale.Fit)
            } else {
                Text(stringResource(R.string.screens_waiting), style = OrbitType.Hint, color = colors.ink3)
            }
        }
        controls?.invoke()
    }
}
