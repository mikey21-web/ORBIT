package com.orbit.assistant.chat.ui

import com.orbit.assistant.cap.sandbox.AttachmentFailure
import com.orbit.assistant.cap.sandbox.AttachmentFailureReason
import com.orbit.assistant.core.agent.QuoteMessage
import com.orbit.assistant.ui.components.keepsKeyboard
import com.orbit.assistant.ui.components.pageBackground
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import com.orbit.assistant.R
import com.orbit.assistant.ui.components.GlassBackdrop
import com.orbit.assistant.ui.components.GlassBar
import com.orbit.assistant.ui.theme.OrbitIcons
import com.orbit.assistant.ui.theme.OrbitSize
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.ui.theme.OrbitType
import com.orbit.assistant.voice.HoldToTalk
import com.orbit.assistant.voice.VoiceSource
import com.orbit.assistant.i18n.trPlural
import com.orbit.assistant.voice.ui.VoiceBarCover
import com.orbit.assistant.voice.ui.VoiceConverting
import com.orbit.assistant.voice.ui.VoiceFloat
import com.orbit.assistant.voice.ui.VoicePlaceholder
import com.orbit.assistant.voice.ui.VoiceSheetHost
import com.orbit.assistant.voice.ui.holdToTalk
import com.orbit.assistant.voice.ui.rememberVoiceHold
import com.orbit.assistant.voice.ui.voiceState

/**
 * \u73bb\u7483\u80f6\u56ca\u8f93\u5165\u680f:\u5de6\u8fb9\u300c\uff0b\u300d,\u53f3\u8fb9\u53d1\u9001(\u6ca1\u5185\u5bb9\u65f6\u7070);\u4efb\u52a1\u5728\u8dd1\u65f6\u591a\u4e00\u4e2a\u505c\u6b62,\u8865\u5145\u6d88\u606f\u5148\u6392\u5728\u8f93\u5165\u680f\u4e0a\u65b9\u3002
 * \u804a\u5929\u8d70\u524d\u53f0:\u524d\u53f0\u5728\u529e\u7684\u4e8b\u5728\u8f93\u5165\u680f\u4e0a\u65b9\u4e00\u6761([DeskTray]),\u8f93\u5165\u680f\u4e0d\u56e0\u4e3a\u540e\u53f0\u4efb\u52a1\u53d8\u5fd9\u3002
 * \u300c\uff0b\u300d\u6253\u5f00\u529f\u80fd\u9762\u677f([onPlus],\u5bf9\u8bdd\u9875\u91cc\u662f\u4ece\u5e95\u90e8\u5347\u8d77\u7684\u5217\u8868)\u3002\u5f85\u53d1\u7684\u9644\u4ef6\u5728\u8f93\u5165\u680f\u4e0a\u65b9\u4e00\u6392([PendingTray])\u3002
 */
@Composable
internal fun Composer(
    modifier: Modifier,
    text: String,
    onText: (String) -> Unit,
    mode: ComposerMode,
    hasHistory: Boolean,
    onSend: () -> Unit,
    onStop: () -> Unit,
    /** \u524d\u53f0\u5728\u56de\u8bdd\u6216\u5b83\u6d3e\u51fa\u7684\u4e8b\u8fd8\u5728\u8dd1:\u548c [ComposerMode.Busy] \u4e00\u6837,\u6ca1\u5b57\u65f6\u53f3\u8fb9\u662f\u505c\u6b62\u3002 */
    working: Boolean = false,
    /** \u8fd9\u4e2a\u5bf9\u8bdd\u660e\u786e\u6392\u961f\u3001\u8fd8\u6ca1\u5f00\u59cb\u7684\u4e0b\u4e00\u4ef6\u3002 */
    queued: List<com.orbit.assistant.task.QueuedFollowUp> = emptyList(),
    onQueueActions: (com.orbit.assistant.task.QueuedFollowUp) -> Unit = {},
    onCancelQueued: (String) -> Unit = {},
    onEditQueued: (String) -> Unit = {},
    onStartQueued: () -> Unit = {},
    /** \u6c99\u7bb1\u5c31\u7eea\u65f6\u5c31\u6709\u300c\uff0b\u300d;\u70b9\u5f00\u662f\u529f\u80fd\u9762\u677f\u3002 */
    onPlus: (() -> Unit)? = null,
    /** \u9644\u4ef6\u5df2\u542f\u7528\u4f46\u6b64\u523b\u4e0d\u80fd\u52a0:\u300c\uff0b\u300d\u8fd8\u5728,\u70b9\u4e86\u53ea\u7ed9\u63d0\u793a\u3002 */
    attachBlocked: Boolean = false,
    attachments: List<PendingAttachment> = emptyList(),
    importing: Boolean = false,
    rejected: List<AttachmentFailure> = emptyList(),
    overLimit: Int = 0,
    onRemove: (String) -> Unit = {},
    onDismissRejected: () -> Unit = {},
    /** \u8f93\u5165\u6846\u4e0a\u65b9\u7684\u672c\u5bf9\u8bdd\u4e3b\u6a21\u578b\u5165\u53e3\u3002 */
    mainModel: MainModelUi = MainModelUi(),
    onMainModel: () -> Unit = {},
    /** \u8981\u968f\u4e0b\u4e00\u53e5\u8bdd\u53d1\u51fa\u53bb\u7684\u5f15\u7528;\u6709\u65f6\u8f93\u5165\u6846\u4e0a\u65b9\u4e00\u5f20\u5c0f\u6761,× \u53bb\u6389\u3002 */
    quote: QuoteMessage.Quote? = null,
    onRemoveQuote: () -> Unit = {},
    editRequest: Int = 0,
    /** \u8f93\u5165\u680f\u540e\u9762\u90a3\u5c42\u5185\u5bb9\u7684\u753b\u9762;\u4e3a null \u65f6\u8f93\u5165\u680f\u4e0d\u505a\u6a21\u7cca\u3001\u7528\u4e0d\u900f\u660e\u5e95\u3002 */
    backdrop: GlassBackdrop? = null,
    reduceMotion: Boolean = false,
    /** \u6309\u4f4f\u8bf4\u8bdd\u4ece\u8fd9\u91cc\u5f00\u4f1a\u8bdd;null \u65f6\u8f93\u5165\u6846\u53ea\u80fd\u6253\u5b57\u3002 */
    voice: VoiceSource? = null,
    /** \u8bf4\u5b8c\u7684\u5b57;\u8c03\u7528\u65b9\u628a\u5b83\u63a5\u5728\u5df2\u6709\u7684\u5b57\u540e\u9762,\u4e0d\u81ea\u52a8\u53d1\u9001\u3002 */
    onVoiceText: (String) -> Unit = {},
    /** \u677e\u5f00\u5728\u300c\u5728\u542c\u300d\u5361\u7247\u91cc(\u300c\u677e\u5f00 \u53d1\u9001\u300d)\u8bf4\u5b8c\u7684\u5b57:\u8c03\u7528\u65b9\u63a5\u4e0a\u5df2\u6709\u7684\u5b57\u76f4\u63a5\u53d1\u51fa\u3002\u6ca1\u7ed9\u65f6\u6ca1\u6709\u300c\u677e\u5f00 \u53d1\u9001\u300d\u3002 */
    onVoiceSend: ((String) -> Unit)? = null,
    /** \u300c\u8fd8\u4e0d\u80fd\u8bed\u97f3\u8f93\u5165\u300d\u91cc\u7684\u300c\u53bb\u9009\u300d:\u5230\u8bbe\u7f6e\u91cc\u9009\u8f6c\u6587\u5b57\u3002 */
    onPickSpeech: () -> Unit = {},
    /** \u542c\u7b52\u6309\u94ae:\u8fdb\u8bed\u97f3\u901a\u8bdd;\u4e3a null \u65f6\u4e0d\u663e\u793a\u3002 */
    /** \u4efb\u52a1\u5728\u8dd1\u65f6\u8bf4\u7684\u8bdd\u4ea4\u7ed9\u8c01:\u5361\u7247\u9876\u4e0a\u5199\u300c\u63d2\u8bdd\u7ed9\u300e…\u300f\u300d\u3002 */
    steerTarget: String? = null,
    /** \u6309\u7740\u8bf4\u8bdd\u65f6\u4e3a true:\u5bf9\u8bdd\u5185\u5bb9\u8ddf\u7740\u865a\u5316\u3002 */
    onVoiceHolding: (Boolean) -> Unit = {},
    sendFromIme: Boolean = false,
    draftKey: String? = null,
    /** \u8fd9\u6761\u4f1a\u8bdd\u524d\u53f0\u6d3e\u8fc7\u7684\u4efb\u52a1:\u6709\u5728\u529e\u7684\u5c31\u5728\u8f93\u5165\u680f\u4e0a\u65b9\u4e00\u6761\u8fdb\u5ea6\u6761\u3002 */
    deskTasks: List<com.orbit.assistant.core.frontdesk.DeskTaskView> = emptyList(),
    /** \u8fdb\u5ea6\u6761\u91cc\u4e00\u4ef6\u7684\u300c\u505c\u6b62\u300d\u3002 */
    onStopTask: (String) -> Unit = {},
    /** \u8fdb\u5ea6\u6761\u91cc\u4e00\u4ef6\u7684\u300c\u67e5\u770b\u8be6\u7ec6\u8fc7\u7a0b\u300d\u3002 */
    onTaskDetail: (String) -> Unit = {},
) {
    val c = OrbitTheme.colors
    var fieldFocused by remember { mutableStateOf(false) }
    // \u5e95\u90e8\u4ece\u9875\u9762\u5e95\u8272\u6de1\u51fa\u5230\u900f\u660e,\u8f93\u5165\u680f\u662f\u6d6e\u5728\u4e0a\u9762\u7684\u73bb\u7483
    val fade = remember(c) { Brush.verticalGradient(0f to c.bg.copy(alpha = 0f), 0.25f to c.bg, 1f to c.bg) }
    val busy = mode == ComposerMode.Busy
    val context = LocalContext.current
    // \u9644\u4ef6\u529f\u80fd\u5f00\u7740\u5c31\u4fdd\u7559\u300c\uff0b\u300d;\u6b64\u523b\u4e0d\u80fd\u52a0\u65f6\u53ea\u63d0\u793a,\u4e0d\u5c55\u5f00\u9762\u677f
    val showAttach = onPlus != null || attachBlocked
    val density = LocalDensity.current
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val field = remember { FocusRequester() }
    val ime = WindowInsets.ime
    val nav = WindowInsets.navigationBars
    // \u300c\u677e\u5f00 \u53d1\u9001\u300d\u548c\u53d1\u9001\u952e\u4e00\u6837\u76f4\u63a5\u53d1\u51fa
    val vh = androidx.compose.runtime.key(draftKey) { rememberVoiceHold(voice, onVoiceText, onVoiceSend?.let { send -> { text -> send(text) } }) }
    val vState = voiceState(vh)
    val voiceHolding = vh?.holding == true
    LaunchedEffect(voiceHolding) { onVoiceHolding(voiceHolding) }
    LaunchedEffect(editRequest) {
        if (editRequest > 0) {
            field.requestFocus()
            keyboard?.show()
        }
    }
    // \u8f93\u5165\u6846\u805a\u7126\u65f6\u957f\u6309\u7559\u7ed9\u7cfb\u7edf\u7684\u9009\u5b57\u3001\u7c98\u8d34(\u60ac\u6d6e\u3001\u5206\u4f53\u3001\u5b9e\u4f53\u952e\u76d8\u4e5f\u4e00\u6837);\u6ca1\u805a\u7126\u65f6\u8f93\u5165\u6846\u4e0a\u76d6\u4e00\u5c42\u6309\u4f4f\u8bf4\u8bdd\u7684\u624b\u52bf
    val voiceGesture = vh != null && (!fieldFocused || voiceHolding)
    // \u952e\u76d8\u4ece\u5f39\u7740\u5230\u6536\u8d77(\u8fd4\u56de\u952e\u3001\u952e\u76d8\u81ea\u5df1\u7684\u6536\u8d77\u952e):\u8f93\u5165\u6846\u8ddf\u7740\u5931\u7126,\u53c8\u80fd\u6309\u4f4f\u8bf4\u8bdd\u3002\u53ea\u770b\u952e\u76d8\u7684\u53d8\u5316,\u5b9e\u4f53\u952e\u76d8(\u4ece\u4e0d\u5f39\u51fa)\u4e0d\u53d7\u5f71\u54cd
    LaunchedEffect(ime, density, vh != null) {
        if (vh == null) return@LaunchedEffect
        var wasUp = false
        snapshotFlow { ime.getBottom(density) > 0 }.collect { up ->
            if (wasUp && !up && fieldFocused) focus.clearFocus()
            wasUp = up
        }
    }
    // \u8f93\u5165\u6846\u5916\u9762\u7684\u5b57\u4e00\u53d8(\u8bf4\u5b8c\u586b\u8fdb\u6765\u3001\u70b9\u4e86\u793a\u4f8b),\u5149\u6807\u653e\u5230\u672b\u5c3e,\u63a5\u7740\u8bf4\u6216\u63a5\u7740\u6253\u90fd\u5728\u540e\u9762
    var fieldValue by remember { mutableStateOf(TextFieldValue(text, TextRange(text.length))) }
    val shownValue = if (fieldValue.text == text) fieldValue else TextFieldValue(text, TextRange(text.length))
    Box(
        modifier.fillMaxWidth()
            .pageBackground(c.bg, fade)
            .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
            .padding(start = ComposerInset, end = ComposerInset, top = 10.dp, bottom = 6.dp),
    ) {
        Column(Modifier.fillMaxWidth()) {
            DeskTray(deskTasks, reduceMotion, backdrop, onStopTask, onTaskDetail)
            FollowUpTray(
                queued, active = mode != ComposerMode.Idle,
                onEdit = onEditQueued, onCancel = onCancelQueued, onStartNow = onStartQueued, onActions = onQueueActions,
            )
            quote?.let { QuoteChip(it, onRemoveQuote, Modifier.padding(bottom = 6.dp)) }
            MainModelChip(mainModel, busy = busy || working, onClick = onMainModel, modifier = Modifier.padding(bottom = 6.dp))
            if (attachments.isNotEmpty()) PendingTray(attachments, onRemove, Modifier.padding(bottom = 2.dp))
            if (importing || rejected.isNotEmpty() || overLimit > 0) {
                Column(Modifier.fillMaxWidth().padding(start = 4.dp, bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (importing) Text(AttachCopy.IMPORTING, style = OrbitType.Caption, color = c.ink3)
                    if (rejected.isNotEmpty() || overLimit > 0) {
                        // \u8d85\u9650\u63d0\u793a\u5199\u5f53\u524d\u6863\u4f4d,\u4e0d\u518d\u786c\u7f16\u7801 200 MiB
                        val ctx = LocalContext.current
                        val attachmentLimitLabel = remember(ctx) {
                            trPlural(R.plurals.settings_attachment_file_limit_mb_n, com.orbit.assistant.settings.FeatureFlags.get(ctx).attachmentMaxMb())
                        }
                        val why = listOfNotNull(
                            rejected.takeIf { it.isNotEmpty() }?.map { failure ->
                                when (failure.reason) {
                                    AttachmentFailureReason.TOO_LARGE -> stringResource(R.string.chat_attach_too_large, failure.name, attachmentLimitLabel)
                                    AttachmentFailureReason.LOW_DEVICE_SPACE -> stringResource(R.string.chat_attach_low_device_space, failure.name)
                                    AttachmentFailureReason.WORKSPACE_LIMIT -> stringResource(R.string.chat_attach_workspace_limit, failure.name)
                                    AttachmentFailureReason.IO_ERROR -> stringResource(R.string.chat_attach_io_error, failure.name)
                                }
                            }?.joinToString("\n"),
                            overLimit.takeIf { it > 0 }?.let(AttachCopy::overLimit),
                        ).joinToString("\n")
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(why, Modifier.weight(1f), style = OrbitType.Caption, color = c.warn)
                            TextLink(stringResource(R.string.ok_got_it), onDismissRejected)
                        }
                    }
                }
            }
            if (vh != null) {
                val title = if (busy && !steerTarget.isNullOrBlank()) stringResource(R.string.voice_steer_to, steerTarget)
                else stringResource(R.string.voice_listening)
                VoiceFloat(vh, vState, title, backdrop, reduceMotion)
            }
            Box(Modifier.fillMaxWidth()) {
            // \u5b9e\u5e95\u5361\u7247:\u534a\u900f\u660e\u73bb\u7483\u5728\u4e24\u884c\u8eab\u540e\u886c\u7684\u5e95\u4e0d\u4e00\u81f4\u4f1a\u663e\u51fa\u4e24\u4e2a\u8272,\u8f93\u5165\u680f\u4e0d\u8d70\u9ad8\u65af\u6a21\u7cca
            GlassBar(Modifier.fillMaxWidth().keepsKeyboard()) {
                val canSend = AttachTray.canSend(text, attachments, importing)
                // \u4e24\u884c:\u7b2c\u4e00\u884c\u7eaf\u8f93\u5165,\u7b2c\u4e8c\u884c\u6309\u94ae;\u5b57\u518d\u591a\u6309\u94ae\u6392\u5e03\u4e5f\u4e0d\u52a8
                Column(Modifier.weight(1f)) {
                    // start 14dp:\u6587\u5b57\u5de6\u7f18\u5bf9\u9f50\uff0b\u56fe\u6807\u53ef\u89c6\u5de6\u7f18(40dp \u6309\u94ae\u5185 20dp \u56fe\u6807\u5c45\u4e2d,\u5b57\u5f62\u81ea\u8eab\u518d\u5185\u7f29\u7ea6 4dp)
                    Box(Modifier.fillMaxWidth().padding(start = 14.dp, end = 8.dp, top = 4.dp)) {
                        val converting = vState is HoldToTalk.State.Converting
                        if (text.isEmpty() && !converting) {
                            if (vh != null) VoicePlaceholder(mode)
                            else Text(ChatCopy.placeholder(mode, hasHistory), style = OrbitType.Body, color = c.ink3, maxLines = 1)
                        }
                        BasicTextField(
                            shownValue,
                            { v -> fieldValue = v; if (v.text != text) onText(v.text) },
                            Modifier.fillMaxWidth().testTag("composer-field").focusRequester(field)
                                .alpha(if (converting) 0f else 1f)
                                .onFocusChanged { fieldFocused = it.isFocused },
                            textStyle = OrbitType.Body.copy(color = c.ink, textDirection = TextDirection.Content),
                            cursorBrush = SolidColor(c.accent),
                            maxLines = 5,
                            keyboardOptions = if (sendFromIme) KeyboardOptions(imeAction = ImeAction.Send) else KeyboardOptions.Default,
                            keyboardActions = if (sendFromIme) KeyboardActions(onSend = {
                                if (AttachTray.canSend(text, attachments, importing)) onSend()
                            }) else KeyboardActions.Default,
                        )
                        // \u670d\u52a1\u5546\u677e\u5f00\u540e\u5728\u8f6c:\u8f93\u5165\u6846\u91cc\u8f6c\u5708,\u8f6c\u597d\u7684\u5b57\u586b\u8fdb\u6765
                        if (converting) VoiceConverting(Modifier.align(Alignment.CenterStart))
                        if (voiceGesture && vh != null) {
                            Box(Modifier.matchParentSize().holdToTalk(vh) { field.requestFocus(); keyboard?.show() })
                        }
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        if (showAttach) {
                            val label = AttachCopy.ADD
                            val blockedHint = stringResource(R.string.attach_blocked_running)
                            Box(
                                Modifier.size(OrbitSize.IconButton).clip(CircleShape)
                                    .clickable(enabled = !importing, onClickLabel = label, onClick = {
                                        if (attachBlocked) {
                                            Toast.makeText(context, blockedHint, Toast.LENGTH_SHORT).show()
                                        } else onPlus?.invoke()
                                    }),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(OrbitIcons.Plus, label, Modifier.size(20.dp), tint = c.ink)
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        // \u8bdd\u7b52\u5e38\u9a7b:\u6309\u4f4f\u624d\u542c,\u70b9\u4e00\u4e0b\u63d0\u793a\u6309\u4f4f(\u5f15\u64ce\u4e0d\u53ef\u7528\u5219\u76f4\u63a5\u5f39\u8bf4\u660e\u9875);\u952e\u76d8\u51fa\u6765\u4ee5\u540e\u957f\u6309\u8f93\u5165\u6846\u7559\u7ed9\u7cfb\u7edf\u9009\u5b57
                        if (vh != null) {
                            val hint = stringResource(R.string.voice_hold_to_talk)
                            Box(
                                Modifier.size(OrbitSize.IconButton).testTag("composer-mic").holdToTalk(vh) { if (vh.engineUsable) vh.toast = hint else vh.explainUnavailable() },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(OrbitIcons.Mic, hint, Modifier.size(OrbitSize.Icon), tint = c.ink)
                            }
                        }
                        // \u5728\u5e72\u6d3b\u65f6(\u4efb\u52a1\u5728\u8dd1\u3001Orbit \u5728\u56de\u8bdd\u6216\u6d3e\u51fa\u7684\u4e8b\u5728\u8dd1)\u6ca1\u5b57\u5c31\u505c\u6b62;\u5199\u4e86\u5b57\u505c\u6b62\u8ba9\u4f4d\u7ed9\u53d1\u9001,\u53d1\u51fa\u53bb\u7684\u8bdd\u4ea4\u7ed9 Orbit
                        if ((busy || working) && !canSend) {
                            Box(
                                Modifier.size(OrbitSize.IconButton).clip(CircleShape)
                                    .clickable(onClickLabel = stringResource(R.string.chat_stop), onClick = onStop),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(OrbitIcons.Stop, stringResource(R.string.chat_stop), Modifier.size(26.dp), tint = c.ink)
                            }
                        }
                        if (!(busy || working) || canSend) {
                            // \u53ef\u53d1\u65f6\u9ed1\u5e95\u767d\u7bad\u5934(\u4e3b\u64cd\u4f5c);\u7a7a\u8f93\u5165\u7070\u5e95\u7070\u7bad\u5934——\u53d1\u9001\u662f\u4e3b\u884c\u52a8,\u7a7a\u6001\u4e5f\u6709\u5706\u5e95\u548c\uff0b/\u8bdd\u7b52\u62c9\u5f00\u5c42\u7ea7,\u4f46\u7070\u7bad\u5934\u8868\u660e\u8fd8\u4e0d\u53ef\u7528\u3002\u5168\u7528 token,\u6df1\u8272\u4e3b\u9898\u81ea\u52a8\u53cd\u8f6c
                            Box(
                                Modifier.size(OrbitSize.IconButton)
                                    .clip(CircleShape)
                                    .background(if (canSend) c.ink else c.neutralSoft)
                                    .clickable(enabled = canSend, onClickLabel = stringResource(R.string.chat_send)) { onSend() },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(OrbitIcons.Up, stringResource(R.string.chat_send), Modifier.size(20.dp), tint = if (canSend) c.bg else c.ink3)
                            }
                        }
                    }
                }
            }
            if (vh != null) VoiceBarCover(vh, vState, reduceMotion, Modifier.matchParentSize())
            }
            if (vh != null) VoiceSheetHost(vh, onPickSpeech)
        }
    }
}
