package com.orbit.assistant.capsule

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.graphics.TransformOrigin
import com.orbit.assistant.R
import com.orbit.assistant.i18n.tr
import com.orbit.assistant.task.ConfirmationNotifier
import com.orbit.assistant.task.TaskService
import com.orbit.assistant.chat.ui.ChatCopy
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.ui.theme.animationsOff
import kotlinx.coroutines.delay

// \u80f6\u56ca:\u5361\u7247\u3001\u8bed\u97f3\u9762\u677f\u4e0e\u80f6\u56ca\u672c\u4f53\u7684\u754c\u9762
/** \u5361\u7247\u7a97\u53e3\u91cc:\u5c55\u5f00\u65f6\u662f\u5361\u7247,\u6536\u8d77\u65f6\u7a97\u53e3\u5148\u663e\u5f0f\u9690\u85cf\u3001\u5185\u5bb9\u968f\u540e\u6e05\u7a7a\u3002\u6807\u9898\u680f\u7684\u7535\u6e90\u6309\u94ae\u70b9\u8fc7\u65f6\u6362\u6210\u9000\u51fa\u7684\u786e\u8ba4\u3002
 * \u975e\u6807\u51c6\u6863\u65f6\u6574\u5f20\u5361\u6362 [Density.zoomed] \u7684\u5bc6\u5ea6\u6e32\u67d3:\u5bbd\u3001\u5b57\u3001\u95f4\u8ddd\u7b49\u6bd4\u7f29\u653e;\u9ad8\u5ea6\u4e0a\u9650\u4ecd\u6309\u771f\u5b9e\u5c4f\u5e55\u9ad8\u6362\u7b97(\u5728 Provider \u91cc toDp)\u3002 */
@Composable
internal fun CapsuleController.CardOverlay() {
    val c = card ?: return
    OrbitTheme(reduceMotion = animationsOff(context)) {
        val scale = last?.cardScale ?: CapsuleCardScale.DEFAULT
        CompositionLocalProvider(
            LocalDensity provides LocalDensity.current.zoomed(scale.factor),
            LocalCapsuleCardScale provides scale,
        ) {
            val height = if (cardHeight > 0) with(LocalDensity.current) { cardHeight.toDp() } else Dp.Unspecified
            OverlayMotion(open = !closing, origin = ::cardOrigin, onClosed = ::closed, onOpened = {
                cardOut = true
                syncWindowVisibility()
            }) {
                if (quitConfirm) QuitCard(actions, height)
                else CapsuleCard(
                    c, preview, zoomed, actions, { elapsed(it) }, input = inputUi, thread = thread, height = height, onHandle = ::onHandle,
                    queuedCount = CapsuleCards.conversationOf(c)?.let { id ->
                        followUps.count { it.conversationId == id && !it.claimed && it.source == com.orbit.assistant.task.QueuedSource.Explicit }
                    } ?: 0,
                    onQueued = { CapsuleCards.conversationOf(c)?.let(::open) },
                )
            }
        }
    }
}

/** \u9762\u677f\u7a97\u53e3\u91cc:\u6309\u7740\u8bf4\u8bdd\u65f6\u6574\u5c4f\u7684\u90a3\u4e00\u5c42,\u8d34\u7740\u4e00\u9897\u6b64\u523b\u7684\u4f4d\u7f6e;\u5e73\u65f6\u4ec0\u4e48\u90fd\u6ca1\u6709\u3002 */
@Composable
internal fun CapsuleController.VoicePanelOverlay() {
    if (!talk.active) return
    val a = windowOn?.overlays()?.area()
    val top = placedY + room()
    val bottom = placedY + (window?.height ?: 0) - room()
    OrbitTheme(reduceMotion = animationsOff(context)) {
        CapsuleVoicePanel(talk, top, bottom.coerceAtLeast(top), a?.insetTop ?: 0, a?.insetBottom ?: 0)
    }
}

/** \u8fb9\u4e0a\u90a3\u4e2a\u7a97\u53e3\u91cc:\u4e00\u9897\u3001\u80f6\u56ca\u6216\u90a3\u4e00\u6761;\u5361\u7247\u51fa\u6765\u540e\u662f\u7a7a\u7684,\u5361\u7247\u5f80\u56de\u7f29\u65f6\u4e00\u9897\u540c\u65f6\u4ece\u8fb9\u4e0a\u5192\u51fa\u6765\u3002\u80f6\u56ca\u4e0a\u95ea\u7740\u4e00\u53e5\u65f6\u663e\u793a\u90a3\u53e5\u3002 */
@Composable
internal fun CapsuleController.CapsuleOverlay() {
    val shown = view ?: return
    if (card != null && cardOut && !closing) return
    val n = note
    val v = if (n == null || shown.kind == CapsuleKind.HandedOver) shown
        else shown.copy(kind = n.kind, text = n.text, detail = null, count = 0, needCount = 0, pill = true, widthEpoch = -n.id)
    if (edgeHidden) {
        OrbitTheme(reduceMotion = animationsOff(context)) {
            CapsuleEdgeContent(dock.side, alpha) {
                resetTaps()
                wake()
                place()
            }
        }
        return
    }
    val talking = talk.active && !talk.released
    OrbitTheme(reduceMotion = animationsOff(context)) {
        OverlayMotion(open = true, origin = { TransformOrigin(if (dock.side == DockSide.Right) 1f else 0f, 0.5f) }, onClosed = {}) {
            CapsuleContent(
                v,
                onTap = ::tapCapsule,
                onSendScreen = ::previewScreen,
                flash = flash,
                onStop = { v.runKey?.let { TaskService.cancel(context, it) } },
                onHandBack = { v.runKey?.let { TaskService.handBack(context, runKey = it) } },
                side = dock.side,
                tapLabel = when {
                    n?.opensOrbit == true -> tr(R.string.capsule_voice_open)
                    v.kind == CapsuleKind.Idle -> CapsuleCopy.TALK
                    v.kind == CapsuleKind.Notice -> tr(R.string.notice_hint_open)
                    else -> CapsuleCopy.EXPAND
                },
                onSwapSide = if (v.kind == CapsuleKind.HandedOver) null else ::swapSide,
                alpha = alpha,
                holding = talking && talk.byTouch,
                onTalk = if (canTalk()) ::toggleTalk else null,
                talkLabel = tr(if (talking && !talk.byTouch) R.string.capsule_voice_send else R.string.capsule_voice_talk),
            )
        }
    }
}

/** \u7528\u65f6,\u6bcf\u79d2\u66f4\u65b0;\u4e0d\u663e\u793a\u7528\u65f6\u65f6\u4e3a null\u3002 */
@Composable
internal fun CapsuleController.elapsed(startedAt: Long?): String? {
    if (startedAt == null) return null
    val now by produceState(System.currentTimeMillis(), startedAt) {
        while (true) {
            value = System.currentTimeMillis()
            delay(1_000L - value % 1_000L)
        }
    }
    return ChatCopy.clock(now - startedAt)
}

internal fun CapsuleController.appLabel(pkg: String): String = appLabels.getOrPut(pkg) { ConfirmationNotifier.appLabel(context, pkg) }

internal fun CapsuleController.reasonLabel(reason: String): String? = when (reason) {
    "captcha" -> R.string.takeover_reason_captcha
    "login" -> R.string.takeover_reason_login
    "access_blocked" -> R.string.takeover_reason_access_blocked
    "payment" -> R.string.takeover_reason_payment
    // \u300c\u9700\u8981\u4f60\u51b3\u5b9a\u300d\u63a5\u5728\u300c\u9700\u8981\u4f60\uff1a\u300d\u540e\u9762\u91cd\u590d\u4e86,\u7528\u6a21\u578b\u5199\u7684\u8bdd
    else -> null
}?.let(context::getString)
