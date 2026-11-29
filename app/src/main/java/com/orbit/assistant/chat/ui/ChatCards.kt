package com.orbit.assistant.chat.ui

import com.orbit.assistant.ui.components.DirectionalIcon
import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.orbit.assistant.R
import com.orbit.assistant.chat.SharedFile
import com.orbit.assistant.task.ConfirmationCopy
import com.orbit.assistant.takeover.Takeover
import com.orbit.assistant.task.TaskService
import com.orbit.assistant.ui.components.ButtonKind
import com.orbit.assistant.ui.components.ButtonSize
import com.orbit.assistant.ui.components.OrbitButton
import com.orbit.assistant.ui.components.OrbitCard
import com.orbit.assistant.ui.components.cardSurface
import com.orbit.assistant.ui.theme.OrbitIcons
import com.orbit.assistant.ui.theme.OrbitShapes
import com.orbit.assistant.ui.theme.OrbitSize
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.ui.viewer.FileViewer
import com.orbit.assistant.ui.theme.OrbitType
import com.orbit.assistant.voice.VoicePlayback
import kotlinx.coroutines.launch
import com.orbit.assistant.settings.ui.StatusCopy
import com.orbit.assistant.ui.MarkdownText

/**
 * \u8981\u4f60\u52a8\u624b\u7684\u51e0\u5f20\u5361\u7247(\u63a5\u7ba1\u3001\u540c\u610f\u4e00\u6b21\u3001\u6682\u505c)\u4e0a\u6309\u94ae\u843d\u5230\u54ea\u4ef6\u4efb\u52a1:\u804a\u5929\u9875\u81ea\u5df1\u7684\u4e00\u95ee\u4e00\u7b54\u7528 [of],
 * \u6b63\u5728\u529e\u7684\u4e00\u4ef6\u4e8b(\u6309\u5b83\u7684\u7f16\u53f7)\u7531\u4e3b\u804a\u5929\u7684\u95ee\u9898\u5361\u7ed9,\u70b9\u4e86\u53ea\u4f5c\u7528\u4e8e\u90a3\u4e00\u4ef6\u3002
 */
internal class NeedOps(
    val cancel: () -> Unit, val resume: () -> Unit, val takeOver: () -> Unit, val handBack: () -> Unit,
    val finishedMyself: () -> Unit, val skip: () -> Unit, val approve: (Int) -> Unit, val decline: (Int) -> Unit,
) {
    companion object {
        fun of(vm: ChatViewModel) = NeedOps(vm::cancel, vm::resume, vm::takeOver, vm::handBack, vm::finishedMyself, vm::skip, vm::approve, vm::decline)
    }
}

/** \u63a5\u7ba1\u3001\u540c\u610f\u4e00\u6b21\u3001\u6682\u505c\u8fd9\u4e09\u5f20\u5361\u7247;[title] \u7ed9\u4e86\u5c31\u76d6\u8fc7\u9ed8\u8ba4\u6807\u9898(\u4e3b\u804a\u5929\u7684\u95ee\u9898\u5361\u5e26\u4e0a\u8fd9\u4ef6\u4e8b\u7684\u540d\u5b57)\u3002\u5176\u4f59\u72b6\u6001\u4e0d\u753b\u3002 */
@Composable
internal fun NeedStatusCard(status: ExchangeStatus, stage: Takeover.Stage, ops: NeedOps, title: String? = null) {
    when (status) {
        is ExchangeStatus.NeedsTakeover -> {
            val label = takeoverReasonLabel(status.reason)
            val heading = title ?: if (label != null) stringResource(R.string.takeover_title_reason, stringResource(label)) else stringResource(R.string.takeover_title)
            val handedOver = stage == Takeover.Stage.HandedOver
            val text = if (handedOver) stringResource(R.string.takeover_handed_over_hint) else status.message
            // \u4ed8\u6b3e\u7684\u5546\u54c1\u3001\u91d1\u989d\u3001\u5730\u5740\u5355\u72ec\u6210\u884c:\u8fd9\u5f20\u5361\u7247\u5c31\u662f\u4ed8\u6b3e\u524d\u7684\u786e\u8ba4
            val body = listOfNotNull(text, StatusCopy.paymentLines(status.item, status.amount, status.address)).joinToString("\n")
            NeedCard(heading, body, footer = { TextLink(stringResource(R.string.action_cancel_task), ops.cancel) }) {
                if (handedOver) {
                    CardButton(stringResource(R.string.action_finished_myself), onClick = ops.finishedMyself)
                    CardButton(stringResource(R.string.action_hand_back), primary = true, onClick = ops.handBack)
                } else {
                    CardButton(stringResource(R.string.action_skip), onClick = ops.skip)
                    CardButton(stringResource(R.string.action_take_over), primary = true, onClick = ops.takeOver)
                }
            }
        }
        // \u53ea\u6709\u82b1\u94b1\u7684\u64cd\u4f5c\u8981\u4f60\u540c\u610f,\u6bcf\u6b21\u53ea\u540c\u610f\u8fd9\u4e00\u6b21
        is ExchangeStatus.NeedsConfirmation -> NeedCard(status.title, status.body + "\n" + ConfirmationCopy.NOTE) {
            CardButton(stringResource(R.string.chat_refuse), onClick = { ops.decline(status.key) })
            CardButton(stringResource(R.string.chat_allow_once), primary = true, onClick = { ops.approve(status.key) })
        }
        is ExchangeStatus.Paused -> NeedCard(title ?: stringResource(if (status.resumable) R.string.chat_paused else R.string.chat_waiting_for_you), status.why) {
            CardButton(stringResource(R.string.action_cancel_task), onClick = ops.cancel)
            if (status.resumable) CardButton(stringResource(R.string.chat_continue), primary = true, onClick = ops.resume)
        }
        else -> Unit
    }
}

@StringRes
fun takeoverReasonLabel(reason: String): Int? = when (reason) {
    "captcha" -> R.string.takeover_reason_captcha
    "login" -> R.string.takeover_reason_login
    "access_blocked" -> R.string.takeover_reason_access_blocked
    "payment" -> R.string.takeover_reason_payment
    "decision" -> R.string.takeover_reason_decision
    else -> null
}

/** \u4e00\u95ee\u4e00\u7b54\u6b64\u523b\u7684\u72b6\u6001:\u8981\u4f60\u505a\u7684\u4e8b\u662f\u4e00\u5f20\u767d\u5361([NeedCard]),\u7ed3\u679c\u76f4\u63a5\u6392\u5728\u80cc\u666f\u4e0a\u3002 */
@Composable
internal fun StatusCard(
    status: ExchangeStatus, stage: Takeover.Stage, vm: ChatViewModel, runId: String?,
    /** \u56de\u7b54\u7684\u957f\u6309\u83dc\u5355\u8ba4\u8fd9\u4e00\u6761\u7528\u7684(\u89c1 [MessageArea])\u3002 */
    key: String,
    /** \u56de\u7b54\u91cc\u7684 /workspace \u5f15\u7528\u5361\u7247\u70b9\u5f00\u8981\u8d70\u8fd9\u4e2a\u5bf9\u8bdd\u7684\u5de5\u4f5c\u533a\u3002 */
    conversationId: String?,
    recover: (Boolean) -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    when (status) {
        ExchangeStatus.Working -> Unit
        ExchangeStatus.WaitingUnlock -> NeedCard(stringResource(R.string.chat_wait_unlock), stringResource(R.string.chat_unlock_body))
        is ExchangeStatus.NeedsTakeover -> NeedStatusCard(status, stage, NeedOps.of(vm))
        is ExchangeStatus.NeedsInput -> {
            val options = status.options.orEmpty()
            val note = stringResource(R.string.no_answer_note, TaskService.INPUT_TIMEOUT_MINUTES)
            NeedCard(
                stringResource(R.string.input_title), stringResource(R.string.chat_input_body, status.prompt, note),
                options = if (options.isEmpty()) null else ({
                    options.forEach { o -> OrbitButton(o, { vm.answer(o) }, Modifier.fillMaxWidth(), kind = ButtonKind.Tonal, size = ButtonSize.Medium) }
                }),
            ) {
                if (options.isEmpty()) CardButton(stringResource(R.string.action_cancel_task), onClick = vm::cancel)
            }
        }
        is ExchangeStatus.NeedsConfirmation, is ExchangeStatus.Paused -> NeedStatusCard(status, stage, NeedOps.of(vm))
        // \u6392\u961f\u7b49\u5f00\u59cb:\u8f6e\u5230\u65f6\u81ea\u52a8\u5f00\u59cb,\u70b9\u7ee7\u7eed\u4e0d\u80fd\u63d2\u961f,\u53ea\u7ed9\u53d6\u6d88
        is ExchangeStatus.Queued -> NeedCard(stringResource(R.string.chat_queued), status.why) {
            CardButton(stringResource(R.string.action_cancel_task), onClick = vm::cancel)
        }
        // \u957f\u6309\u6574\u5757\u56de\u7b54\u5f39\u83dc\u5355;\u590d\u5236\u3001\u5f15\u7528\u7684\u53ea\u662f\u56de\u7b54\u7684\u5b57,\u4e0d\u5e26\u4e0a\u9762\u7684\u63d0\u793a\u3002\u548c\u524d\u53f0\u7684\u56de\u8bdd\u540c\u4e00\u79cd\u7070\u5757:\u6ca1\u6709\u5934\u3001\u6ca1\u6709\u5c3e\u90e8\u6309\u94ae,\u77ed\u7684\u8d34\u5b57\u5bbd
        is ExchangeStatus.Done -> Box(Modifier.padding(bottom = ReplyGap)) {
            AnswerArea(key, status.answer, Modifier.answerSurface()) {
                Column {
                    status.unverifiedLine?.let { line ->
                        Row(Modifier.padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(18.dp).background(OrbitTheme.colors.warnSoft, CircleShape), contentAlignment = Alignment.Center) {
                                Icon(OrbitIcons.Exclaim, null, Modifier.size(11.dp), tint = OrbitTheme.colors.warn)
                            }
                            Text(line, style = OrbitType.Caption, fontWeight = FontWeight.SemiBold, color = OrbitTheme.colors.ink2)
                        }
                    }
                    MarkdownText(status.answer, AnswerText.copy(color = OrbitTheme.colors.ink))
                    OutputRefs(status.answer, conversationId) { item ->
                        val id = conversationId ?: return@OutputRefs
                        scope.launch { if (!AttachFiles.openSent(context, id, item.path)) Toast.makeText(context, AttachCopy.GONE, Toast.LENGTH_SHORT).show() }
                    }
                }
            }
        }
        is ExchangeStatus.Failed -> Column(Modifier.fillMaxWidth().padding(start = 2.dp, end = 2.dp, bottom = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.size(8.dp).background(OrbitTheme.colors.bad, CircleShape))
                Text(stringResource(R.string.chat_not_done), style = OrbitType.BodyStrong, color = OrbitTheme.colors.ink)
            }
            MarkdownText(status.reason, AnswerText.copy(color = OrbitTheme.colors.ink), Modifier.padding(top = 6.dp).answerSurface())
            RecoveryActions(runId, recover)
        }
        // \u505c\u6b62\u540e\u8865\u4e0a\u7684\u4ea4\u4ee3\u5f53\u4f5c\u8fd9\u4e00\u8f6e\u7684\u56de\u7b54,\u6392\u5728\u300c\u5df2\u505c\u6b62\u300d\u4e0b\u9762;\u8fd8\u5728\u5199\u65f6\u4e00\u884c\u5c0f\u5b57
        is ExchangeStatus.Cancelled -> Column(Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
            Text(stringResource(R.string.chat_stopped), Modifier.padding(start = 2.dp), style = OrbitType.Body, color = OrbitTheme.colors.ink2)
            if (status.summarizing) Text(
                StatusCopy.STOP_SUMMARIZING, Modifier.padding(start = 2.dp, top = 4.dp), style = OrbitType.Caption, color = OrbitTheme.colors.ink3,
            )
            status.summary?.let { summary ->
                Box(Modifier.padding(top = 8.dp)) {
                    AnswerArea(key, summary, Modifier.answerSurface()) {
                        Column {
                            MarkdownText(summary, AnswerText.copy(color = OrbitTheme.colors.ink))
                            OutputRefs(summary, conversationId) { item ->
                                val id = conversationId ?: return@OutputRefs
                                scope.launch { if (!AttachFiles.openSent(context, id, item.path)) Toast.makeText(context, AttachCopy.GONE, Toast.LENGTH_SHORT).show() }
                            }
                        }
                    }
                }
            }
            RecoveryActions(runId, recover)
        }
    }
}

/** \u8fd9\u4e00\u8f6e\u751f\u6210\u7684\u97f3\u9891:\u540d\u5b57/\u7a3f\u5b50\u5f00\u5934\u3001\u65f6\u957f\u3001\u64ad\u653e/\u505c\u6b62;\u70b9\u6574\u5f20\u5361\u64ad\u653e,\u518d\u70b9\u505c\u6b62\u3002 */
@Composable
internal fun GeneratedAudioCards(audios: List<com.orbit.assistant.core.chat.GeneratedAudio>, vm: ChatViewModel) {
    val playback by vm.voice.collectAsState()
    val playing = playback is VoicePlayback.Playing || playback is VoicePlayback.Loading
    val c = OrbitTheme.colors
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        audios.forEach { a ->
            Row(
                Modifier.fillMaxWidth().cardSurface(c, OrbitShapes.Card).clip(OrbitShapes.Card)
                    .clickable(role = Role.Button) { if (playing) vm.stopSpeaking() else vm.playAudio(a.path) }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(Modifier.size(36.dp).background(c.neutralSoft, FileTileShape), contentAlignment = Alignment.Center) {
                    Icon(OrbitIcons.Sound, null, Modifier.size(20.dp), tint = c.ink)
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        a.text?.lineSequence()?.firstOrNull()?.take(80)?.takeIf { it.isNotBlank() } ?: stringResource(R.string.chat_audio),
                        style = FileName, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        listOfNotNull(
                            a.durationMs?.let { secondsLabel(it) },
                            stringResource(if (playing) R.string.chat_audio_stop else R.string.chat_audio_play),
                        ).joinToString(" · "),
                        style = FileMeta, color = if (playing) c.accent else c.ink3, maxLines = 1,
                    )
                }
            }
        }
    }
}

/** \u8fd9\u4e00\u8f6e\u751f\u6210\u7684\u89c6\u9891:\u9996\u5e27\u5c01\u9762\u3001\u65f6\u957f\u3001\u70b9\u5f00\u7528\u7cfb\u7edf\u64ad\u653e\u5668\u3002 */
@Composable
internal fun GeneratedVideoCards(videos: List<com.orbit.assistant.core.chat.GeneratedVideo>, vm: ChatViewModel) {
    val c = OrbitTheme.colors
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        videos.forEach { v ->
            val poster by produceState<android.graphics.Bitmap?>(null, v.path) { value = vm.loadVideoPoster(v.path) }
            Row(
                Modifier.fillMaxWidth().cardSurface(c, OrbitShapes.Card).clip(OrbitShapes.Card)
                    .clickable(role = Role.Button) { vm.playVideo(v.path) }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    Modifier.size(64.dp, 40.dp).background(c.neutralSoft, FileTileShape).clip(FileTileShape),
                    contentAlignment = Alignment.Center,
                ) {
                    val frame = poster
                    if (frame != null) Image(frame.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    else Icon(OrbitIcons.Camera, null, Modifier.size(20.dp), tint = c.ink)
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        v.prompt?.lineSequence()?.firstOrNull()?.take(80)?.takeIf { it.isNotBlank() }
                            ?: stringResource(R.string.chat_video),
                        style = FileName, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        listOfNotNull(
                            v.durationMs?.let { secondsLabel(it) },
                            v.width.takeIf { it > 0 }?.let { w -> "$w×${v.height}" },
                            stringResource(R.string.chat_video_play),
                        ).joinToString(" · "),
                        style = FileMeta, color = c.ink3, maxLines = 1,
                    )
                }
            }
        }
    }
}

private fun secondsLabel(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    return "%d:%02d".format(total / 60, total % 60)
}

/** \u7ec8\u6001\u540e\u65e7\u73b0\u573a\u5df2\u7ecf\u91ca\u653e:\u4e24\u4e2a\u6309\u94ae\u90fd\u5f00\u65b0\u8fd0\u884c,\u533a\u522b\u53ea\u662f\u662f\u5426\u6cbf\u7528\u6458\u8981\u91cc\u7684\u5df2\u786e\u8ba4\u8fdb\u5ea6\u3002 */
@Composable
private fun RecoveryActions(runId: String?, recover: (Boolean) -> Unit) {
    if (runId == null) return
    Row(
        Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(top = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        CardButton(stringResource(R.string.chat_restart_task), onClick = { recover(false) })
        CardButton(stringResource(R.string.chat_resume_checkpoint), primary = true, onClick = { recover(true) })
    }
}

/**
 * \u300c\u9700\u8981\u4f60\u300d\u5361\u7247(\u8981\u4f60\u5904\u7406\u3001\u63d0\u95ee\u3001\u786e\u8ba4\u3001\u6682\u505c\u3001\u9501\u5c4f\u3001\u88ab\u62e6\u4e0b):\u767d\u5361,\u6807\u9898\u524d\u4e00\u4e2a\u6a59\u8272\u5706\u70b9,\u4e0b\u9762\u8bf4\u660e;
 * [options] \u662f\u4e00\u5217\u53ef\u70b9\u7684\u7b54\u6848;\u6309\u94ae\u5e76\u6392,\u6b21\u8981\u7684\u5728\u5de6(\u6d45\u8272)\u3001\u4e3b\u8981\u7684\u5728\u53f3(\u84dd\u8272);[footer] \u5728\u6700\u4e0b\u9762\u3002
 */
@Composable
internal fun NeedCard(
    title: String,
    body: String,
    footer: (@Composable () -> Unit)? = null,
    options: (@Composable () -> Unit)? = null,
    buttons: (@Composable RowScope.() -> Unit)? = null,
) {
    val c = OrbitTheme.colors
    OrbitCard(Modifier.padding(top = 8.dp, bottom = 12.dp)) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.size(8.dp).background(c.warnSolid, CircleShape))
                Text(title, style = NeedTitle, color = c.ink)
            }
            Text(body, Modifier.padding(top = 6.dp), style = CardBody, color = c.ink2)
            if (options != null) {
                Column(Modifier.padding(top = 14.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) { options() }
            }
            if (buttons != null) {
                Row(
                    Modifier.padding(top = 14.dp).fillMaxWidth().height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) { buttons() }
            }
            footer?.let { Box(Modifier.padding(top = 10.dp).fillMaxWidth(), contentAlignment = Alignment.Center) { it() } }
        }
    }
}

@Composable
internal fun RowScope.CardButton(text: String, primary: Boolean = false, onClick: () -> Unit) {
    OrbitButton(
        text, onClick, Modifier.weight(1f).fillMaxHeight(),
        kind = if (primary) ButtonKind.Primary else ButtonKind.Tonal, size = ButtonSize.Medium, maxLines = 2,
    )
}

@Composable
internal fun TextLink(text: String, onClick: () -> Unit) {
    Text(text, Modifier.clip(OrbitShapes.Pill).clickable(onClick = onClick).padding(4.dp), style = OrbitType.Caption, color = OrbitTheme.colors.ink3)
}

/** \u5bfc\u51fa\u5230\u300c\u4e0b\u8f7d/Orbit\u300d\u7684\u6587\u4ef6:\u5c0f\u5361\u7247,\u540d\u5b57\u3001\u5927\u5c0f\u548c\u5b58\u653e\u5904;\u70b9\u4e86\u80fd\u770b\u7684\u5728 App \u91cc\u6253\u5f00([FileViewer]),\u5176\u4f59\u4ea4\u7ed9\u7cfb\u7edf\u91cc\u80fd\u6253\u5f00\u5b83\u7684 App\u3002 */
@Composable
internal fun FileCards(files: List<SharedFile>) {
    val context = LocalContext.current
    val c = OrbitTheme.colors
    Column(Modifier.fillMaxWidth().padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (f in files) {
            Row(
                Modifier.fillMaxWidth().cardSurface(c, OrbitShapes.Card).clip(OrbitShapes.Card)
                    .clickable(onClickLabel = stringResource(R.string.chat_open), role = Role.Button) { openShared(context, f) }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(36.dp).background(c.neutralSoft, FileTileShape), contentAlignment = Alignment.Center) {
                    Icon(OrbitIcons.Doc, null, Modifier.size(20.dp), tint = c.ink)
                }
                Column(Modifier.weight(1f)) {
                    Text(f.name, style = FileName, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        "${ChatViewModel.sizeLabel(f.size)} · ${f.savedAs.substringBeforeLast('/')}",
                        style = FileMeta, color = c.ink3, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                DirectionalIcon(OrbitIcons.Chevron, null, Modifier.size(OrbitSize.SmallIcon), tint = c.ink3)
            }
        }
    }
}

private fun openShared(context: Context, f: SharedFile) = FileViewer.open(context, Uri.parse(f.uri), f.name)

// ---------- \u8f93\u5165\u680f ----------
