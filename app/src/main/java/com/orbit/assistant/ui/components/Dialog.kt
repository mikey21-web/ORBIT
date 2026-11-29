package com.orbit.assistant.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import com.orbit.assistant.R
import com.orbit.assistant.ui.MarkdownText
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.ui.theme.OrbitType
import com.orbit.assistant.ui.theme.OrbitRadius
import com.orbit.assistant.ui.theme.OrbitShapes

/**
 * App \u5185\u7edf\u4e00\u5f39\u7a97\uff1a\u4fdd\u7559\u8c03\u7528\u65b9\u7684\u5185\u5bb9\u3001\u52a8\u4f5c\u548c\u6d4b\u8bd5\u6807\u8bc6\uff0c\u53ea\u7edf\u4e00\u5bb9\u5668\u3001\u6b63\u6587\u5c42\u7ea7\u4e0e\u64cd\u4f5c\u533a\u3002
 * \u64cd\u4f5c\u4ecd\u7531\u8c03\u7528\u65b9\u63d0\u4f9b\uff1b\u8fd9\u91cc\u53ea\u7ed9\u5b83\u4eec\u4e00\u81f4\u7684\u6d45\u8272\u5e95\u3001\u5706\u89d2\u548c\u6392\u5e03\uff0c\u4e0d\u628a\u786e\u8ba4\u903b\u8f91\u6536\u8fdb\u7ec4\u4ef6\u3002
 */
@Composable
fun OrbitDialog(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
    confirmButton: @Composable () -> Unit = {},
    dismissButton: (@Composable () -> Unit)? = null,
    properties: DialogProperties = DialogProperties(),
) {
    val c = OrbitTheme.colors
    AlertDialog(
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        title = title?.let { content ->
            {
                CompositionLocalProvider(
                    LocalContentColor provides c.ink,
                    LocalTextStyle provides OrbitType.Title,
                ) { content() }
            }
        },
        text = text?.let { content ->
            {
                CompositionLocalProvider(
                    LocalContentColor provides c.ink2,
                    LocalTextStyle provides OrbitType.Body,
                ) { content() }
            }
        },
        confirmButton = {
            // \u64cd\u4f5c\u533a\u4e0d\u7528\u5f3a\u8c03\u8272:\u4e24\u4e2a\u6309\u94ae\u540c\u4e00\u6d45\u7070\u5e95,\u786e\u8ba4\u7528\u6b63\u6587\u8272\u52a0\u7c97,\u53d6\u6d88\u7528\u6b21\u8981\u8272;\u8c03\u7528\u65b9\u81ea\u5df1\u7ed9\u7684\u989c\u8272(\u5982\u5220\u9664\u7684\u7ea2)\u7167\u65e7
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (dismissButton != null) {
                    DialogAction(Modifier.weight(1f), c.fill, c.ink2, androidx.compose.ui.text.font.FontWeight.Normal) { dismissButton() }
                }
                DialogAction(Modifier.weight(1f), c.fill, c.ink, androidx.compose.ui.text.font.FontWeight.SemiBold) { confirmButton() }
            }
        },
        shape = OrbitShapes.Sheet,
        containerColor = c.surface,
        titleContentColor = c.ink,
        textContentColor = c.ink2,
        tonalElevation = 0.dp,
        properties = properties,
    )
}

@Composable
private fun DialogAction(
    modifier: Modifier, background: Color, ink: Color,
    weight: androidx.compose.ui.text.font.FontWeight, content: @Composable () -> Unit,
) {
    val shape = OrbitShapes.Button
    val scheme = androidx.compose.material3.MaterialTheme.colorScheme
    // \u6574\u5757\u90fd\u662f\u6309\u94ae:\u628a\u5757\u7684\u5927\u5c0f\u5f53\u6700\u5c0f\u5c3a\u5bf8\u4ea4\u7ed9\u91cc\u9762\u7684\u6309\u94ae,\u8ba9\u5b83\u6491\u6ee1,\u70b9\u5757\u4e0a\u4efb\u4f55\u5730\u65b9\u90fd\u7b97
    Box(
        modifier.heightIn(min = 44.dp).background(background, shape).clip(shape),
        contentAlignment = Alignment.Center,
        propagateMinConstraints = true,
    ) {
        // TextButton \u53d6 primary \u505a\u6587\u5b57\u8272;\u8fd9\u91cc\u6362\u6210\u4e2d\u6027\u8272
        androidx.compose.material3.MaterialTheme(colorScheme = scheme.copy(primary = ink)) {
            CompositionLocalProvider(LocalTextStyle provides OrbitType.Body.copy(fontWeight = weight)) { content() }
        }
    }
}

/** \u901a\u77e5\u578b\u5f39\u7a97\u7684\u6b63\u6587\u548c\u56de\u7b54\u4f7f\u7528\u540c\u4e00\u5957 Markdown \u6392\u7248\uff0c\u4e0d\u628a\u539f\u59cb\u6807\u8bb0\u76f4\u63a5\u4ea4\u7ed9\u7528\u6237\u3002 */
@Composable
fun OrbitNoticeDialog(
    message: String,
    onDismiss: () -> Unit,
    title: String? = null,
    confirmText: String = stringResource(R.string.ok_got_it),
) {
    OrbitDialog(
        onDismissRequest = onDismiss,
        title = title?.let { { Text(it) } },
        text = { MarkdownText(message, OrbitType.Body.copy(color = OrbitTheme.colors.ink2)) },
        confirmButton = { TextButton(onDismiss) { Text(confirmText) } },
    )
}
