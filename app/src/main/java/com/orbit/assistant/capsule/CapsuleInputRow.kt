package com.orbit.assistant.capsule




import com.orbit.assistant.R
import com.orbit.assistant.i18n.tr
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.orbit.assistant.chat.ui.FollowUpMode
import com.orbit.assistant.chat.ui.ScreenCopy
import com.orbit.assistant.chat.ui.ScreenThumb
import com.orbit.assistant.ui.theme.OrbitIcons
import com.orbit.assistant.ui.theme.OrbitShapes
import com.orbit.assistant.ui.theme.OrbitTheme

/**
 * \u5e95\u90e8\u8f93\u5165\u6846:\u5e73\u65f6\u662f\u4e00\u884c\u63d0\u793a(\u6d6e\u5c42\u4e0d\u62a2\u952e\u76d8),\u70b9\u4e86\u6253\u5f00\u6210\u80fd\u6253\u5b57\u7684\u6846\u5e76\u5f39\u51fa\u8f93\u5165\u6cd5;\u56de\u8f66\u6216\u53f3\u8fb9\u7684\u6309\u94ae\u53d1\u51fa\u3002
 * \u6709 [stop] \u65f6\u53f3\u8fb9\u4e00\u76f4\u6709\u9ed1\u8272\u7684\u505c\u6b62\u952e(\u540c\u5bf9\u8bdd\u9875\u8f93\u5165\u680f),\u5199\u4e86\u5b57\u518d\u591a\u4e00\u4e2a\u53d1\u9001\u3002
 */
@Composable
internal fun InputRow(field: CardInput, ui: CardInputUi, actions: CardActions, stop: (() -> Unit)? = null) {
    ui.screen?.let { ScreenChip(it, actions::dropScreen) }
    // \u9009\u4e86\u300c\u6392\u961f\u300d\u65f6\u8f93\u5165\u6846\u7684\u7070\u5b57\u6362\u6210\u300c\u4e0b\u4e00\u4ef6\u4e8b\u300d,\u522b\u8fd8\u5199\u7740\u8865\u5145\u5f53\u524d\u4efb\u52a1
    val shown = if (field.kind == CardInputKind.Steer && ui.followUpMode == FollowUpMode.Queue)
        field.copy(hint = tr(R.string.chat_placeholder_queue)) else field
    Column(Modifier.padding(top = 10.dp).fillMaxWidth()) {
        // \u53ea\u6709\u300c\u8865\u5145/\u6539\u8981\u6c42\u300d\u624d\u9700\u8981\u9009\u4ea4\u7ed9\u5f53\u524d\u4efb\u52a1\u8fd8\u662f\u6392\u4e0b\u4e00\u4ef6;\u56de\u7b54\u3001\u63a5\u7740\u8bf4\u3001\u5f00\u59cb\u65b0\u4efb\u52a1\u4e0d\u663e\u793a
        if (field.kind == CardInputKind.Steer) CapsuleFollowUpMode(ui.followUpMode, actions::setFollowUpMode)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            CameraKey(actions::captureScreen)
            Box(Modifier.weight(1f)) { InputField(shown, ui, actions, stop) }
        }
    }
}

/** \u8f93\u5165\u6846\u5de6\u8fb9\u7684\u622a\u5c4f\u6309\u94ae:\u5706\u94ae\u91cc\u4e00\u5757\u5c4f\u3002 */
@Composable
private fun CameraKey(onClick: () -> Unit) {
    val c = OrbitTheme.colors
    Box(
        Modifier.testTag("capsule-camera").size(38.dp).clip(OrbitShapes.Pill).background(c.ink.copy(alpha = 0.05f))
            .clickable(role = Role.Button, onClickLabel = ScreenCopy.CAMERA, onClick = onClick)
            .semantics { contentDescription = ScreenCopy.CAMERA },
        contentAlignment = Alignment.Center,
    ) {
        Icon(OrbitIcons.Camera, null, Modifier.size(18.dp), tint = c.ink2)
    }
}

/** \u8f93\u5165\u6846\u4e0a\u9762\u90a3\u4e00\u6761:\u7f29\u7565\u56fe\u3001\u300c\u4f60\u6b64\u523b\u7684\u5c4f\u5e55\u300d\u3001App · \u65f6\u523b,\u53f3\u8fb9 × \u4e0d\u8981\u5b83;\u4e0d\u8ba9\u622a\u56fe\u7684\u9875\u9762\u5199\u300c\u6ca1\u622a\u5230\u300d\u3002 */
@Composable
private fun ScreenChip(p: PendingScreen, onRemove: () -> Unit) {
    val c = OrbitTheme.colors
    val s = p.shot.screen
    Row(
        Modifier.testTag("capsule-attachment").padding(top = 8.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp))
            .background(c.ink.copy(alpha = 0.05f)).padding(6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (s.blocked) Box(Modifier.size(34.dp), contentAlignment = Alignment.Center) { Icon(OrbitIcons.Lock, null, Modifier.size(16.dp), tint = c.ink2) }
        else ScreenThumb(p.thumb, 34.dp)
        Column(Modifier.weight(1f)) {
            Text(if (s.blocked) ScreenCopy.BLOCKED else ScreenCopy.TAG, style = Strong.copy(fontSize = 12.5.sp), color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(ScreenCopy.detail(s), style = Sub, color = c.ink2, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Box(
            Modifier.testTag("capsule-attachment-remove").size(26.dp).clip(OrbitShapes.Pill)
                .clickable(role = Role.Button, onClickLabel = ScreenCopy.REMOVE, onClick = onRemove)
                .semantics { contentDescription = ScreenCopy.REMOVE },
            contentAlignment = Alignment.Center,
        ) {
            Icon(OrbitIcons.Close, null, Modifier.size(15.dp), tint = c.ink3)
        }
    }
}

/** \u53d1\u9001\u952e:\u6709\u4e1c\u897f\u53ef\u53d1\u65f6\u662f\u84dd\u5e95,\u5426\u5219\u7070\u7684\u70b9\u4e0d\u4e86\u3002 */
@Composable
private fun SendKey(enabled: Boolean, onSend: () -> Unit, start: Dp = 0.dp) {
    val c = OrbitTheme.colors
    Box(
        Modifier.testTag("capsule-send").padding(start = start).size(KeySize).clip(OrbitShapes.Pill)
            .background(if (enabled) c.accent else c.ink3.copy(alpha = 0.3f))
            .clickable(enabled = enabled, role = Role.Button, onClickLabel = CardCopy.SEND, onClick = onSend)
            .semantics { contentDescription = CardCopy.SEND },
        contentAlignment = Alignment.Center,
    ) {
        Icon(OrbitIcons.Up, null, Modifier.size(17.dp), tint = Color.White)
    }
}

@Composable
private fun InputField(field: CardInput, ui: CardInputUi, actions: CardActions, stop: (() -> Unit)?) {
    val c = OrbitTheme.colors
    val shape = RoundedCornerShape(14.dp)
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    if (!ui.open) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 42.dp).clip(shape).background(c.ink.copy(alpha = 0.05f))
                .padding(end = if (stop != null || ui.screen != null) 4.dp else 0.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.testTag("capsule-input").weight(1f).heightIn(min = 42.dp)
                    .clickable(role = Role.Button, onClickLabel = field.hint, onClick = actions::openInput).padding(horizontal = 12.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                Text(ui.draft.ifEmpty { field.hint }, style = Body, color = if (ui.draft.isEmpty()) c.ink3 else c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            stop?.let { StopKey(it) }
            // \u6302\u7740\u4e00\u5c4f\u65f6\u4e0d\u7528\u6253\u5f00\u8f93\u5165\u6846\u4e5f\u80fd\u76f4\u63a5\u53d1
            if (ui.screen != null) SendKey(true, actions::send, start = if (stop != null) 4.dp else 0.dp)
        }
        return
    }
    LaunchedEffect(Unit) {
        focus.requestFocus()
        keyboard?.show()
    }
    // \u548c\u5bf9\u8bdd\u9875\u4e00\u6837:\u6253\u5f00\u65f6\u3001\u5916\u9762\u7684\u5b57\u4e00\u53d8(\u8bf4\u5b8c\u63a5\u4e0a\u6765),\u5149\u6807\u653e\u5230\u672b\u5c3e,\u63a5\u7740\u6253\u90fd\u5728\u540e\u9762
    var fieldValue by remember { mutableStateOf(TextFieldValue(ui.draft, TextRange(ui.draft.length))) }
    val shownValue = if (fieldValue.text == ui.draft) fieldValue else TextFieldValue(ui.draft, TextRange(ui.draft.length))
    Row(
        Modifier.fillMaxWidth().heightIn(min = 42.dp).clip(shape).background(c.ink.copy(alpha = 0.05f))
            .border(1.dp, c.accent.copy(alpha = 0.5f), shape).padding(start = 12.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f).padding(vertical = 10.dp)) {
            if (ui.draft.isEmpty()) Text(field.hint, style = Body, color = c.ink3, maxLines = 1)
            BasicTextField(
                shownValue, { v -> fieldValue = v; if (v.text != ui.draft) actions.draft(v.text) },
                Modifier.testTag("capsule-field").fillMaxWidth().focusRequester(focus).semantics { contentDescription = field.hint },
                textStyle = Body.copy(color = c.ink, textDirection = TextDirection.Content), maxLines = 4, cursorBrush = SolidColor(c.accent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { if (ui.canSend) actions.send() }),
            )
        }
        stop?.let { StopKey(it) }
        if (stop == null || ui.canSend) SendKey(ui.canSend, actions::send, start = if (stop != null) 4.dp else 0.dp)
    }
}

/** \u80f6\u56ca\u5361\u7247\u91cc\u7684\u7d27\u51d1\u4e8c\u9009\u4e00:\u5f15\u5bfc\u5f53\u524d\u4efb\u52a1 / \u6392\u961f\u4e0b\u4e00\u4ef6\u3002 */
@Composable
private fun CapsuleFollowUpMode(mode: FollowUpMode, onMode: (FollowUpMode) -> Unit) {
    val c = OrbitTheme.colors
    Row(Modifier.fillMaxWidth().padding(bottom = 4.dp).testTag("capsule-follow-up-mode"), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        CapsuleModePill(FollowUpMode.Steer, mode, onMode, tr(R.string.follow_up_steer), "capsule-follow-up-steer")
        CapsuleModePill(FollowUpMode.Queue, mode, onMode, tr(R.string.follow_up_queue), "capsule-follow-up-queue")
    }
}

@Composable
private fun CapsuleModePill(value: FollowUpMode, selected: FollowUpMode, onMode: (FollowUpMode) -> Unit, label: String, tag: String) {
    val c = OrbitTheme.colors
    val on = value == selected
    Box(
        Modifier.testTag(tag).heightIn(min = 26.dp).clip(OrbitShapes.Pill)
            .background(if (on) c.accent else c.fill)
            .clickable(role = Role.Tab, onClickLabel = label) { onMode(value) }
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = Sub, color = if (on) c.onAccent else c.ink2, maxLines = 1)
    }
}

/** \u80f6\u56ca\u5361\u7247\u5e95\u90e8\u7684\u4e00\u884c\u300c\u6392\u961f\u4e2d N \u4ef6\u300d;\u70b9\u5b83\u5230\u5bf9\u8bdd\u9875\u7ba1\u7406\u3002 */
@Composable
internal fun QueuedLine(count: Int, onClick: (() -> Unit)?) {
    if (count <= 0) return
    val c = OrbitTheme.colors
    Row(
        Modifier.fillMaxWidth().padding(top = 6.dp).clip(OrbitShapes.Pill).background(c.fill)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(horizontal = 10.dp, vertical = 5.dp).testTag("capsule-queued"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(OrbitIcons.Clock, null, Modifier.size(14.dp), tint = c.ink3)
        Text(
            tr(R.string.follow_up_count, count) + " · " + tr(R.string.follow_up_queue_hint),
            Modifier.weight(1f), style = Sub, color = c.ink2, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

/** \u8f93\u5165\u6846\u53f3\u8fb9\u7684\u505c\u6b62\u952e:\u9ed1\u5e95\u5706\u94ae\u91cc\u4e00\u4e2a\u65b9\u5757,\u540c\u5bf9\u8bdd\u9875\u8f93\u5165\u680f\u3002 */
@Composable
internal fun StopKey(onStop: () -> Unit) {
    val c = OrbitTheme.colors
    Box(
        Modifier.testTag("capsule-stop").size(KeySize).clip(OrbitShapes.Pill).background(c.ink)
            .clickable(role = Role.Button, onClickLabel = CardCopy.STOP, onClick = onStop)
            .semantics { contentDescription = CardCopy.STOP },
        contentAlignment = Alignment.Center,
    ) {
        Icon(OrbitIcons.Stop, null, Modifier.size(20.dp), tint = c.bg)
    }
}

internal val KeySize = 34.dp

internal const val TITLE_MAX = 12
