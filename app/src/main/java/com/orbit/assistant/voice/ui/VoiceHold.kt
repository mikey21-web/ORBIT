package com.orbit.assistant.voice.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.ActivityCompat
import androidx.lifecycle.compose.LifecycleStartEffect
import com.orbit.assistant.R
import com.orbit.assistant.i18n.tr
import com.orbit.assistant.ui.components.ButtonKind
import com.orbit.assistant.ui.components.ButtonSize
import com.orbit.assistant.ui.components.GlassBackdrop
import com.orbit.assistant.ui.components.GlassBar
import com.orbit.assistant.ui.components.GlassBlurSupported
import com.orbit.assistant.ui.components.OrbitButton
import com.orbit.assistant.ui.components.floatShadow
import com.orbit.assistant.ui.theme.OrbitIcons
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.ui.theme.OrbitType
import com.orbit.assistant.ui.theme.OrbitRadius
import com.orbit.assistant.ui.theme.OrbitShapes
import com.orbit.assistant.voice.HoldToTalk
import com.orbit.assistant.voice.SpeechEngineSpec
import com.orbit.assistant.voice.SpeechFailure
import com.orbit.assistant.voice.VoiceSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import com.orbit.assistant.browser.ui.findActivity
import com.orbit.assistant.chat.ui.ChatCopy
import com.orbit.assistant.chat.ui.ComposerMode
import com.orbit.assistant.chat.ui.Spinner
import com.orbit.assistant.settings.ui.models.edit

/**
 * \u5bf9\u8bdd\u8f93\u5165\u680f\u7684\u6309\u4f4f\u8bf4\u8bdd:\u8f93\u5165\u6846\u4e0a\u7684\u624b\u52bf([holdToTalk])\u3001\u6309\u4f4f\u65f6\u6574\u6761\u53d8\u84dd\u7684\u8f93\u5165\u680f([VoiceBarCover])\u3001
 * \u8f93\u5165\u680f\u4e0a\u65b9\u7684\u300c\u5728\u542c\u300d\u5361\u7247\u548c\u300c\u4e0a\u6ed1 \u53d1\u9001/\u53d6\u6d88\u300d\u63d0\u793a\u3001\u6ca1\u542c\u6e05\u4e4b\u7c7b\u7684\u8f7b\u63d0\u793a([VoiceFloat])\u3001
 * \u300c\u8fd8\u4e0d\u80fd\u8bed\u97f3\u8f93\u5165\u300d\u548c\u5f55\u97f3\u6743\u9650\u7684\u8bf4\u660e([VoiceSheetHost])\u3002\u72b6\u6001\u90fd\u5728 [HoldToTalk] \u91cc,\u8fd9\u91cc\u53ea\u7ba1\u753b\u548c\u63a5\u7ebf\u3002
 */

/** \u6309\u4f4f\u7ea6\u8fd9\u4e48\u4e45(\u6beb\u79d2)\u624d\u5f00\u59cb\u542c;\u4e0d\u5230\u5c31\u662f\u70b9\u4e00\u4e0b\u6253\u5b57\u3002 */
private const val HOLD_MS = 300L

/** \u4ece\u624b\u6307\u6309\u4e0b\u7b97,\u4e0d\u5230\u8fd9\u4e48\u4e45(\u6beb\u79d2)\u677e\u5f00\u5c31\u5f53\u8bef\u89e6\u3001\u6ca1\u542c\u6e05\u3002 */
private const val MIN_TOTAL_MS = 500L

/** \u4e00\u6b21\u6700\u591a\u542c\u8fd9\u4e48\u4e45;\u6700\u540e [COUNTDOWN_MS] \u5361\u7247\u53f3\u4e0b\u89d2\u5012\u6570\u3002 */
private const val MAX_MS = 60_000L
private const val COUNTDOWN_MS = 10_000L

/** \u300c\u5728\u542c\u300d\u5361\u7247\u8fd8\u6ca1\u6392\u597d\u7248\u65f6:\u624b\u6307\u5f80\u4e0a\u6ed1\u8fc7\u8fd9\u4e48\u591a\u5c31\u662f\u300c\u677e\u5f00\u53d6\u6d88\u300d\u3002 */
private val CancelLift = 80.dp

/** \u624b\u6307\u8981\u5f80\u4e0a\u6ed1\u8fc7\u8fd9\u4e48\u591a,\u505c\u5728\u300c\u5728\u542c\u300d\u5361\u7247\u91cc\u624d\u662f\u300c\u677e\u5f00 \u53d1\u9001\u300d;\u62c7\u6307\u7a0d\u5fae\u4e00\u52a8\u4e0d\u4f1a\u5c31\u76f4\u63a5\u53d1\u51fa\u53bb\u3002 */
private val SendLift = 32.dp

/** \u677e\u5f00\u65f6\u624b\u6307\u843d\u5728\u54ea:\u53d6\u6d88\u3001\u76f4\u63a5\u53d1\u9001,\u6216\u90fd\u4e0d\u662f(\u5b57\u586b\u8fdb\u8f93\u5165\u6846)\u3002 */
internal enum class VoiceAim { Fill, Send, Cancel }

/**
 * \u6309\u7740\u8bf4\u8bdd\u65f6\u624b\u6307\u7684\u843d\u70b9\u3002[finger] \u548c [card](\u300c\u5728\u542c\u300d\u5361\u7247)\u90fd\u662f\u6839\u5e03\u5c40\u5750\u6807,[upPx] \u662f\u4ece\u6309\u4e0b\u5904\u5f80\u4e0a\u79fb\u4e86\u591a\u5c11\u3002
 * \u5361\u7247\u8fd8\u6ca1\u6392\u597d\u7248(\u7a7a\u7684)\u65f6\u7167\u65e7\u53ea\u770b\u4e0a\u6ed1\u8ddd\u79bb:\u8fc7\u4e86 [cancelLiftPx] \u662f\u53d6\u6d88\u3002
 * \u6392\u597d\u7248\u540e:\u624b\u6307\u5728\u5361\u7247\u4e0a\u6cbf\u4ee5\u4e0a\u662f\u53d6\u6d88(\u300c\u4e0a\u6ed1 \u53d1\u9001/\u53d6\u6d88\u300d\u7684\u5c0f\u80f6\u56ca\u5c31\u5728\u90a3\u91cc);\u5728\u5361\u7247\u91cc\u3001\u4e14\u4e0a\u6ed1\u8fc7 [sendLiftPx] \u662f\u76f4\u63a5\u53d1\u9001;
 * \u5176\u4f59(\u8fd8\u5728\u8f93\u5165\u680f\u4e0a\u3001\u6216\u5361\u7247\u548c\u8f93\u5165\u680f\u4e4b\u95f4)\u662f\u586b\u8fdb\u8f93\u5165\u6846\u3002\u53ea\u770b\u7eb5\u5411,\u5361\u7247\u672c\u6765\u5c31\u5dee\u4e0d\u591a\u548c\u5c4f\u5e55\u4e00\u6837\u5bbd\u3002
 */
internal fun voiceAim(finger: Offset, card: Rect, upPx: Float, cancelLiftPx: Float, sendLiftPx: Float): VoiceAim = when {
    card.isEmpty -> if (upPx > cancelLiftPx) VoiceAim.Cancel else VoiceAim.Fill
    finger.y < card.top -> VoiceAim.Cancel
    finger.y <= card.bottom && upPx > sendLiftPx -> VoiceAim.Send
    else -> VoiceAim.Fill
}

/** \u5e95\u90e8\u5f39\u5c42:\u54ea\u79cd\u8bf4\u660e\u3002 */
internal sealed interface VoiceSheet {
    data object Permission : VoiceSheet
    /** \u5df2\u7ecf\u5141\u8bb8\u5f55\u97f3,\u8bc6\u522b\u670d\u52a1\u4ecd\u8bf4\u6ca1\u6709\u6743\u9650\u6216\u5f55\u97f3\u51fa\u9519:\u8bf4\u660e\u7cfb\u7edf\u7684\u9ea6\u514b\u98ce\u603b\u5f00\u5173\u548c\u6743\u9650\u7ba1\u7406,\u6216\u88ab\u522b\u7684\u5e94\u7528\u5360\u7528\u3002 */
    data object MicBlocked : VoiceSheet
    data class Unavailable(val why: SpeechEngineSpec.Why) : VoiceSheet
    /** \u7f3a\u5f55\u97f3\u6743\u9650\u7684\u662f\u8bc6\u522b\u670d\u52a1(\u53e6\u4e00\u4e2a\u5e94\u7528),\u4e0d\u662f Orbit:\u8bf4\u660e\u8fd9\u4e00\u70b9,\u300c\u53bb\u8bbe\u7f6e\u300d\u6253\u5f00\u7684\u662f\u5b83\u7684\u8bbe\u7f6e\u9875\u3002 */
    data class ServicePermission(val service: com.orbit.assistant.voice.SpeechServiceTarget) : VoiceSheet
}

/**
 * \u6309\u7740\u65f6\u542c\u5230\u7684\u5b57:\u5b9a\u4e0b\u7684\u6df1\u8272\u3001\u8fd8\u5728\u53d8\u7684\u6d45\u8272\u3002\u653e\u4e0d\u4e0b [maxLines] \u884c\u65f6\u6309 [VoiceCopy.fitHeard] \u53bb\u6389\u524d\u9762\u8bf4\u5b8c\u7684\u6574\u53e5,
 * \u6700\u65b0\u7684\u5b57\u4e00\u76f4\u770b\u5f97\u89c1\u3002\u8f93\u5165\u6846\u548c\u60ac\u6d6e\u80f6\u56ca\u5171\u7528\u3002
 */
@Composable
internal fun HeardText(stable: String, tail: String, style: androidx.compose.ui.text.TextStyle, maxLines: Int, modifier: Modifier = Modifier) {
    val c = OrbitTheme.colors
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    androidx.compose.foundation.layout.BoxWithConstraints(modifier) {
        val width = constraints.maxWidth
        val (shownStable, shownTail) = remember(stable, tail, width, style, maxLines) {
            VoiceCopy.fitHeard(stable, tail) { st, tl ->
                measurer.measure(
                    androidx.compose.ui.text.AnnotatedString(st + tl), style,
                    constraints = androidx.compose.ui.unit.Constraints(maxWidth = width.coerceAtLeast(1)),
                ).lineCount <= maxLines
            }
        }
        Text(
            buildAnnotatedString {
                withStyle(SpanStyle(color = c.ink)) { append(shownStable) }
                withStyle(SpanStyle(color = c.ink2)) { append(shownTail) }
            },
            Modifier.fillMaxWidth(), style = style, maxLines = maxLines, overflow = TextOverflow.Ellipsis,
        )
    }
}

/** \u6309\u4f4f\u8bf4\u8bdd\u65f6\u754c\u9762\u4e0a\u8981\u7684\u6587\u5b57;\u4e0d\u78b0\u754c\u9762,\u5355\u6d4b\u76f4\u63a5\u6d4b\u3002 */
internal object VoiceCopy {
    /** \u4e00\u53e5\u8bf4\u5b8c\u7684\u5730\u65b9:\u8fd9\u4e9b\u6807\u70b9\u4e4b\u540e\u65ad\u5f00\u3002 */
    private val sentenceEnd = setOf('\u3002', '\uff01', '\uff1f', '\uff1b', '!', '?', ';', '.', '…', '\n')

    /**
     * \u6309\u7740\u65f6\u542c\u5230\u7684\u5b57\u592a\u591a\u3001\u5361\u7247\u91cc\u653e\u4e0d\u4e0b\u65f6:\u4ece\u524d\u9762\u53bb\u6389\u5df2\u7ecf\u8bf4\u5b8c\u7684\u6574\u53e5([stable] \u91cc\u53e5\u53f7\u3001\u95ee\u53f7\u7b49\u4e4b\u540e\u65ad\u5f00),\u524d\u9762\u52a0\u300c…\u300d,
     * \u7559\u4e0b\u6700\u8fd1\u7684\u51e0\u53e5\u548c\u8fd8\u5728\u8bf4\u7684 [tail];\u53ea\u5269\u8fd8\u5728\u8bf4\u7684\u90a3\u53e5\u4e5f\u653e\u4e0d\u4e0b\u65f6,\u7559\u5b83\u7684\u672b\u5c3e\u3002[fits] \u91cf\u4e00\u6bb5\u5b57(\u5b9a\u4e0b\u7684\u3001\u8fd8\u5728\u53d8\u7684)\u653e\u4e0d\u653e\u5f97\u4e0b\u3002
     * \u53ea\u6539\u663e\u793a,\u4ea4\u51fa\u53bb\u7684\u6587\u5b57\u4e0d\u53d8\u3002
     */
    fun fitHeard(stable: String, tail: String, fits: (String, String) -> Boolean): Pair<String, String> {
        if (fits(stable, tail)) return stable to tail
        val cuts = stable.indices.filter { stable[it] in sentenceEnd && it + 1 < stable.length }.map { it + 1 }
        for (cut in cuts) {
            val rest = ELLIPSIS + stable.substring(cut).trimStart()
            if (fits(rest, tail)) return rest to tail
        }
        if (fits(ELLIPSIS, tail)) return ELLIPSIS to tail
        // \u8fd8\u5728\u8bf4\u7684\u90a3\u53e5\u81ea\u5df1\u5c31\u653e\u4e0d\u4e0b:\u627e\u80fd\u653e\u4e0b\u7684\u6700\u957f\u672b\u5c3e
        var lo = 0
        var hi = tail.length
        while (lo < hi) {
            val mid = (lo + hi + 1) / 2
            if (fits(ELLIPSIS, tail.takeLast(mid))) lo = mid else hi = mid - 1
        }
        return ELLIPSIS to tail.takeLast(lo)
    }

    private const val ELLIPSIS = "…"

    /** \u5361\u7247\u9876\u4e0a\u7684\u5c0f\u6807\u7b7e:\u7528\u7684\u662f\u54ea\u4e2a\u8f6c\u6587\u5b57\u3002 */
    fun engine(spec: SpeechEngineSpec): String = when (spec) {
        is SpeechEngineSpec.Doubao -> tr(R.string.speech_doubao_model)
        is SpeechEngineSpec.FunAsr -> tr(R.string.speech_funasr_model)
        is SpeechEngineSpec.Bailian -> spec.model
        is SpeechEngineSpec.System -> tr(if (spec.onDevice) R.string.voice_engine_phone_offline else R.string.voice_engine_phone)
        is SpeechEngineSpec.Provider -> spec.model
        is SpeechEngineSpec.Vendor -> spec.model
        is SpeechEngineSpec.Unavailable -> ""
    }

    /** \u5931\u8d25\u65f6\u8f93\u5165\u680f\u4e0a\u65b9\u90a3\u4e00\u53e5;\u6743\u9650\u3001\u5f15\u64ce\u7528\u4e0d\u4e86\u5e73\u65f6\u8d70\u8bf4\u660e\u5f39\u5c42,\u8fd9\u91cc\u53ea\u7ed9\u4e00\u53e5\u6807\u9898\u515c\u5e95\u3002 */
    fun failure(why: SpeechFailure): String = when (why) {
        SpeechFailure.Busy -> tr(R.string.voice_busy)
        SpeechFailure.Network -> tr(R.string.voice_network)
        SpeechFailure.MicUnavailable, SpeechFailure.AudioError -> tr(R.string.voice_mic_unavailable)
        // \u670d\u52a1\u5546\u7684\u9519\u6cbf\u7528\u6a21\u578b\u51fa\u9519\u65f6\u7684\u8bf4\u6cd5(\u989d\u5ea6\u3001Key\u3001\u627e\u4e0d\u5230\u6a21\u578b……)
        is SpeechFailure.Provider -> tr(R.string.voice_provider_failed, why.error.message.orEmpty())
        SpeechFailure.NoPermission -> tr(R.string.voice_permission_title)
        is SpeechFailure.ServiceNoPermission -> tr(R.string.voice_service_permission_title)
        is SpeechFailure.Unavailable -> tr(R.string.voice_unavailable_title)
    }

    val NO_MATCH get() = tr(R.string.voice_no_match)

    fun unavailable(why: SpeechEngineSpec.Why): String = when (why) {
        SpeechEngineSpec.Why.DoubaoNotConfigured -> tr(R.string.speech_doubao_missing)
        SpeechEngineSpec.Why.BailianNotConfigured -> tr(R.string.speech_bailian_missing)
        SpeechEngineSpec.Why.NoSystemNoModel -> tr(R.string.voice_unavailable_no_engine)
        SpeechEngineSpec.Why.SystemGone -> tr(R.string.voice_unavailable_system_gone)
        SpeechEngineSpec.Why.SystemNoResponse -> tr(R.string.voice_unavailable_system_silent)
        SpeechEngineSpec.Why.SystemFailed -> tr(R.string.voice_unavailable_system_failed)
        SpeechEngineSpec.Why.ProviderGone -> tr(R.string.voice_unavailable_provider_gone)
        SpeechEngineSpec.Why.Off -> tr(R.string.voice_unavailable_off)
    }

    /** \u6700\u540e\u5341\u79d2\u7684\u5012\u6570;\u8fd8\u65e9\u65f6\u4e3a null\u3002 */
    fun countdown(elapsedMs: Long): String? {
        val left = MAX_MS - elapsedMs
        if (left > COUNTDOWN_MS) return null
        return tr(R.string.voice_left, ((left + 999) / 1000).toInt().coerceAtLeast(0))
    }
}

/** \u5f55\u97f3\u6743\u9650\u88ab\u62d2\u8fc7\u7684\u8bb0\u53f7:\u7cfb\u7edf\u4e0d\u518d\u5f39\u6846\u65f6(\u62d2\u8fc7\u3001\u4e5f\u4e0d\u8be5\u518d\u89e3\u91ca)\u6539\u5f39\u8bf4\u660e,\u6309\u94ae\u76f4\u8fbe App \u7684\u6743\u9650\u9875\u3002 */
private object MicPermission {
    private const val PREFS = "voice_input"
    private const val DENIED = "mic_denied"

    fun denied(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(DENIED, false)

    fun record(context: Context, granted: Boolean) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(DENIED, !granted).apply()
}

/**
 * \u8f93\u5165\u680f\u4e00\u6b21\u6309\u4f4f\u8bf4\u8bdd\u7684\u754c\u9762\u72b6\u6001:\u624b\u6307\u662f\u4e0d\u662f\u8fd8\u6309\u7740([holding])\u3001\u5361\u7247\u4e0a\u7684\u5f15\u64ce\u6807\u7b7e\u3001\u5f39\u5c42\u548c\u8f7b\u63d0\u793a\u3002
 * \u5f00\u4f1a\u8bdd\u3001\u8f6c\u4e8b\u4ef6\u3001\u6536\u5c3e\u90fd\u4ea4\u7ed9 [hold]\u3002
 */
@Stable
internal class VoiceHold(private val voice: VoiceSource, private val scope: CoroutineScope) {
    // \u300c\u592a\u77ed\u300d\u6309\u624b\u6307\u6309\u4e0b\u7b97\u4e0d\u5230\u534a\u79d2:\u5f00\u59cb\u542c\u65f6\u5df2\u7ecf\u6309\u4e86 HOLD_MS,\u72b6\u6001\u673a\u53ea\u518d\u6570\u5269\u4e0b\u7684
    val hold = HoldToTalk(clock = SystemClock::elapsedRealtime, maxMs = MAX_MS, minMs = MIN_TOTAL_MS - HOLD_MS)

    /** \u5f15\u64ce\u73b0\u5728\u4e0d\u53ef\u7528(\u8bc6\u522b\u670d\u52a1\u6ca1\u54cd\u5e94/\u6ca1\u914d\u670d\u52a1\u5546)\u3002\u624b\u52bf\u7167\u5e38\u8fdb\u8bed\u97f3\u6d41\u7a0b(begin \u5f39\u8bf4\u660e\u9875),\u8fd9\u53ea\u51b3\u5b9a\u70b9\u8bdd\u7b52\u662f\u63d0\u793a\u8fd8\u662f\u76f4\u63a5\u5f39\u8bf4\u660e\u3002 */
    internal val engineUsable: Boolean get() = voice.spec() !is SpeechEngineSpec.Unavailable

    /** \u70b9\u8bdd\u7b52\u65f6\u5f15\u64ce\u4e0d\u53ef\u7528:\u5f39\u300c\u8fd8\u4e0d\u80fd\u8bed\u97f3\u8f93\u5165\u300d\u8bf4\u660e\u9875(\u539f\u56e0 + \u53bb\u9009\u5f15\u64ce\u7684\u8def),\u529f\u80fd\u4e0d\u53ef\u7528\u4e5f\u4e0d\u88c5\u6b7b\u3002 */
    fun explainUnavailable() {
        toast = null
        (voice.spec() as? SpeechEngineSpec.Unavailable)?.let { sheet = VoiceSheet.Unavailable(it.why) }
    }

    /** \u957f\u6309\u5f00\u59cb\u4ee5\u540e\u624b\u6307\u8fd8\u6ca1\u79bb\u5f00\u3002 */
    var holding by mutableStateOf(false)
        private set
    var engine by mutableStateOf("")
        private set
    var sheet by mutableStateOf<VoiceSheet?>(null)
    var toast by mutableStateOf<String?>(null)

    /** \u6709\u5f55\u97f3\u6743\u9650\u65f6\u8fd4\u56de true;\u6ca1\u6709\u65f6\u53bb\u8981(\u6216\u5f39\u8bf4\u660e)\u5e76\u8fd4\u56de false,\u8fd9\u4e00\u6b21\u4e0d\u5f00\u59cb\u3002\u7531\u754c\u9762\u88c5\u4e0a(\u8981 Activity)\u3002 */
    internal var ensureMic: () -> Boolean = { true }
    internal var haptic: () -> Unit = {}
    private var collector: Job? = null

    /**
     * \u300c\u5728\u542c\u300d\u5361\u7247\u5728\u6839\u5e03\u5c40\u91cc\u7684\u4f4d\u7f6e,\u5361\u7247\u6392\u597d\u7248\u540e\u62a5\u4e0a\u6765\u3002\u677e\u5f00\u540e\u5361\u7247\u8fd8\u5728(\u5728\u7b49\u5b57)\u65f6\u7167\u6837\u7559\u7740:
     * \u8fd9\u65f6\u518d\u6309\u4f4f,\u5361\u7247\u6ca1\u52a8\u3001\u4e0d\u4f1a\u518d\u62a5\u4e00\u6b21\u3002
     */
    internal var cardAt = Rect.Zero
    /** \u8c03\u7528\u65b9\u80fd\u76f4\u63a5\u53d1\u51fa\u65f6\u624d\u6709\u300c\u677e\u5f00 \u53d1\u9001\u300d;\u4e0d\u80fd\u65f6\u624b\u6307\u5728\u5361\u7247\u91cc\u4e5f\u53ea\u662f\u586b\u8fdb\u8f93\u5165\u6846\u3002 */
    internal var canSend = false

    /**
     * \u957f\u6309\u5230\u65f6:\u5148\u770b\u80fd\u4e0d\u80fd\u7528\u3001\u6709\u6ca1\u6709\u6743\u9650,\u90fd\u884c\u624d\u5f00\u59cb\u542c\u3002
     * \u4e0a\u4e00\u6bb5\u677e\u5f00\u540e\u8fd8\u5728\u8f6c(\u670d\u52a1\u5546\u5361\u4f4f\u3001\u6216\u81ea\u5e26\u8bc6\u522b\u5728\u6536\u5c3e)\u4e5f\u53ef\u4ee5\u91cd\u65b0\u6309:\u4e0a\u4e00\u6bb5\u4e0d\u8981\u4e86,\u7531 [HoldToTalk.press] \u53d6\u6d88\u3002
     */
    fun begin() {
        if (holding) return
        toast = null
        hold.reset()
        val spec = voice.spec()
        if (spec is SpeechEngineSpec.Unavailable) {
            sheet = VoiceSheet.Unavailable(spec.why)
            return
        }
        if (!ensureMic()) return
        haptic()
        val session = voice.start()
        engine = VoiceCopy.engine(spec)
        hold.press(session)
        holding = true
        collector?.cancel()
        collector = scope.launch { session.events.collect { hold.onEvent(it) } }
    }

    /** \u624b\u6307\u79fb\u5230\u4e86\u6839\u5e03\u5c40\u91cc\u7684 [finger],\u6bd4\u6309\u4e0b\u5904\u5f80\u4e0a [upPx]:\u7b97\u51fa\u843d\u70b9\u544a\u8bc9\u72b6\u6001\u673a\u3002 */
    fun move(finger: Offset, upPx: Float, cancelLiftPx: Float, sendLiftPx: Float) {
        if (!holding) return
        val aim = voiceAim(finger, cardAt, upPx, cancelLiftPx, sendLiftPx)
        hold.aim(cancel = aim == VoiceAim.Cancel, send = aim == VoiceAim.Send && canSend)
    }

    /** \u624b\u6307\u79bb\u5f00:\u4ea4\u7ed9\u72b6\u6001\u673a(\u53d6\u6d88\u3001\u76f4\u63a5\u53d1\u9001\u3001\u592a\u77ed\u3001\u6536\u5c3e)\u3002 */
    fun end() {
        if (!holding) return
        holding = false
        hold.release()
    }

    /** \u624b\u52bf\u88ab\u6253\u65ad\u3001\u79bb\u5f00\u9875\u9762\u3001\u8f6c\u5c4f\u3001App \u5230\u540e\u53f0:\u8fd9\u4e00\u6bb5\u4e0d\u8981\u4e86\u3002 */
    fun abort() {
        holding = false
        hold.dispose()
        collector?.cancel()
        collector = null
    }
}

private val IdleState = MutableStateFlow<HoldToTalk.State>(HoldToTalk.State.Idle)

/**
 * \u8f93\u5165\u680f\u8981\u7684\u90a3\u4e00\u4efd [VoiceHold];\u6ca1\u6709 [voice] \u6216\u7528\u6237\u5728\u8bbe\u7f6e\u91cc\u9009\u4e86\u300c\u4e0d\u7528\u300d\u65f6\u4e3a null(\u8f93\u5165\u6846\u53ea\u80fd\u6253\u5b57)\u3002
 * \u8bf4\u5b8c\u7684\u5b57\u4ea4\u7ed9 [onText];\u677e\u5f00\u5728\u300c\u677e\u5f00 \u53d1\u9001\u300d\u4e0a\u65f6\u4ea4\u7ed9 [onSend],\u76f4\u63a5\u53d1\u51fa\u3002\u6ca1\u6709 [onSend] \u65f6\u6ca1\u6709\u300c\u677e\u5f00 \u53d1\u9001\u300d\u3002
 */
@Composable
internal fun rememberVoiceHold(voice: VoiceSource?, onText: (String) -> Unit, onSend: ((String) -> Unit)? = null): VoiceHold? {
    val off = remember(voice) {
        val spec = voice?.spec()
        voice == null || (spec is SpeechEngineSpec.Unavailable && spec.why == SpeechEngineSpec.Why.Off)
    }
    val scope = rememberCoroutineScope()
    val vh = remember(voice, off) { if (off || voice == null) null else VoiceHold(voice, scope) } ?: return null
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        MicPermission.record(context, granted)
    }
    vh.haptic = { haptics.performHapticFeedback(HapticFeedbackType.LongPress) }
    vh.canSend = onSend != null
    vh.ensureMic = {
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) true
        else {
            // \u7b2c\u4e00\u6b21\u6309\u4f4f\u624d\u8981\u6743\u9650;\u62d2\u8fc7\u4e14\u7cfb\u7edf\u4e0d\u518d\u5f39\u6846\u65f6,\u6539\u6210\u8bf4\u660e + \u53bb\u7cfb\u7edf\u8bbe\u7f6e
            val activity = context.findActivity()
            val blocked = MicPermission.denied(context) && activity != null &&
                !ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.RECORD_AUDIO)
            if (blocked) vh.sheet = VoiceSheet.Permission else launcher.launch(Manifest.permission.RECORD_AUDIO)
            false
        }
    }
    val state by vh.hold.state.collectAsState()
    LaunchedEffect(state) {
        when (val s = state) {
            is HoldToTalk.State.Done -> {
                if (s.send && onSend != null) onSend(s.text) else onText(s.text)
                vh.hold.reset()
            }
            is HoldToTalk.State.Problem -> {
                when (val why = s.why) {
                    null -> vh.toast = VoiceCopy.NO_MATCH
                    is SpeechFailure.Unavailable -> vh.sheet = VoiceSheet.Unavailable(why.why)
                    // \u5f55\u97f3\u6743\u9650\u8fd8\u6ca1\u7ed9:\u7167\u65e7\u5f39\u7cfb\u7edf\u6846\u6216\u300c\u53bb\u8bbe\u7f6e\u300d\u3002\u5df2\u7ecf\u7ed9\u4e86\u4ecd\u62a5\u6ca1\u6709\u6743\u9650,\u6216\u8bc6\u522b\u670d\u52a1\u62a5\u5f55\u97f3\u51fa\u9519:
                    // \u53e6\u5f39\u8bf4\u660e(\u7cfb\u7edf\u7684\u9ea6\u514b\u98ce\u603b\u5f00\u5173\u3001\u6743\u9650\u7ba1\u7406)\u3002\u9ea6\u514b\u98ce\u8d77\u4e0d\u6765\u7684\u5176\u4ed6\u60c5\u51b5\u7167\u65e7\u63d0\u793a\u53ef\u80fd\u88ab\u5360\u7528
                    // \u67e5\u5f97\u51fa\u6765\u662f\u8bc6\u522b\u670d\u52a1\u81ea\u5df1\u6ca1\u6709\u5f55\u97f3\u6743\u9650:\u8bf4\u660e\u662f\u5b83,\u5e26\u7528\u6237\u53bb\u5b83\u7684\u8bbe\u7f6e\u9875(\u53bb Orbit \u7684\u6743\u9650\u9875\u662f\u6307\u9519\u4e86\u5730\u65b9)
                    is SpeechFailure.ServiceNoPermission -> vh.sheet = VoiceSheet.ServicePermission(why.service)
                    SpeechFailure.NoPermission -> if (vh.ensureMic()) vh.sheet = VoiceSheet.MicBlocked
                    SpeechFailure.AudioError -> vh.sheet = VoiceSheet.MicBlocked
                    else -> vh.toast = VoiceCopy.failure(why)
                }
                vh.hold.reset()
            }
            else -> Unit
        }
    }
    // \u6309\u7740\u65f6\u7531\u754c\u9762\u63a8\u7740\u8d70:\u8ba1\u65f6\u3001\u5230 60 \u79d2\u6536\u5c3e(\u5f55\u97f3\u5230\u70b9\u81ea\u5df1\u505c,\u4e0d\u6536\u5c3e\u5b57\u5c31\u4e22\u4e86)
    val listening = state is HoldToTalk.State.Listening
    LaunchedEffect(listening) {
        while (listening) {
            delay(100)
            vh.hold.tick()
        }
    }
    LaunchedEffect(vh.toast) {
        val t = vh.toast ?: return@LaunchedEffect
        delay(if (t == VoiceCopy.NO_MATCH) 2_000 else 3_500)
        vh.toast = null
    }
    // \u79bb\u5f00\u9875\u9762\u3001\u8f6c\u5c4f\u3001App \u5230\u540e\u53f0:\u4e22\u6389\u6b63\u5728\u8bf4\u7684\u8fd9\u4e00\u6bb5
    LifecycleStartEffect(vh) { onStopOrDispose { vh.abort() } }
    return vh
}

/** [vh] \u6b64\u523b\u7684\u72b6\u6001;\u6ca1\u6709 [vh] \u65f6\u4e00\u76f4\u662f\u5e73\u65f6\u3002 */
@Composable
internal fun voiceState(vh: VoiceHold?): HoldToTalk.State = (vh?.hold?.state ?: IdleState).collectAsState().value

/**
 * \u76d6\u5728\u6ca1\u805a\u7126\u7684\u8f93\u5165\u6846\u4e0a\u7684\u624b\u52bf:\u70b9\u4e00\u4e0b\u7167\u65e7\u6253\u5b57([onTap] \u805a\u7126\u5f39\u952e\u76d8),\u6309\u4f4f\u7ea6 0.3 \u79d2\u5f00\u59cb\u542c,
 * \u6309\u7740\u5f80\u4e0a\u6ed1\u8fdb\u300c\u5728\u542c\u300d\u5361\u7247\u662f\u76f4\u63a5\u53d1\u9001\u3001\u6ed1\u8fc7\u5361\u7247\u4e0a\u6cbf\u662f\u53d6\u6d88(\u89c1 [voiceAim]),\u677e\u5f00\u4ea4\u7ed9\u72b6\u6001\u673a\u3002
 */
@Composable
internal fun Modifier.holdToTalk(vh: VoiceHold, onTap: () -> Unit): Modifier {
    val density = LocalDensity.current
    val cancelLift = with(density) { CancelLift.toPx() }
    val sendLift = with(density) { SendLift.toPx() }
    // \u624b\u52bf\u8fd9\u5757\u5728\u6839\u5e03\u5c40\u91cc\u7684\u4f4d\u7f6e:\u624b\u6307\u7684\u5750\u6807\u662f\u76f8\u5bf9\u5b83\u7684,\u5361\u7247\u7684\u662f\u6839\u5e03\u5c40\u7684
    val origin = remember { arrayOf(Offset.Zero) }
    return onGloballyPositioned { origin[0] = it.positionInRoot() }.pointerInput(vh, cancelLift, sendLift) {
        awaitEachGesture {
            val down = awaitFirstDown()
            down.consume()
            // true:\u70b9\u4e00\u4e0b;false:\u624b\u6307\u52a8\u4e86\u6216\u6ca1\u4e86,\u4e0d\u7b97\u6211\u4eec\u7684;null:\u6309\u6ee1\u4e86\u5f00\u59cb\u542c——\u5f15\u64ce\u4e0d\u53ef\u7528\u4e5f\u7531 begin \u5f39\u8bf4\u660e\u9875,\u529f\u80fd\u5165\u53e3\u4e0d\u6d88\u5931
            val tapped = withTimeoutOrNull<Boolean>(HOLD_MS) {
                var result: Boolean? = null
                while (result == null) {
                    val ch = awaitPointerEvent().changes.firstOrNull { it.id == down.id }
                    result = when {
                        ch == null -> false
                        !ch.pressed -> { ch.consume(); true }
                        (ch.position - down.position).getDistance() > viewConfiguration.touchSlop -> false
                        else -> null
                    }
                }
                result
            }
            when (tapped) {
                true -> { onTap(); return@awaitEachGesture }
                false -> return@awaitEachGesture
                null -> Unit
            }
            vh.begin()
            if (!vh.holding) {
                // \u6ca1\u8d77\u542c:\u8bf4\u660e\u9875/\u6743\u9650\u6846\u5df2\u7ecf\u5f39\u51fa\u6765\u4e86\u3002\u6309\u4f4f\u4e86\u5c31\u7559\u7740\u8bf4\u660e\u9875——\u8fd9\u662f\u7528\u6237\u53d1\u73b0\u8bed\u97f3\u5165\u53e3\u3001\u88ab\u5e26\u53bb\u8bbe\u7f6e\u7684\u8def;
                // \u4e0d\u8db3\u534a\u79d2\u677e\u624b\u7167\u65e7\u56de\u9000\u70b9\u6309:\u6536\u6389\u8bf4\u660e\u9875\u3001\u5f53\u70b9\u6309\u5904\u7406,\u4e0d\u5403\u624b\u52bf
                while (true) {
                    val ch = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: return@awaitEachGesture
                    if (!ch.pressed) {
                        ch.consume()
                        if (ch.uptimeMillis - down.uptimeMillis < MIN_TOTAL_MS) { vh.sheet = null; onTap() }
                        return@awaitEachGesture
                    }
                    ch.consume()
                }
            }
            var ended = false
            try {
                while (true) {
                    val ch = awaitPointerEvent().changes.firstOrNull { it.id == down.id }
                    if (ch == null || !ch.pressed) {
                        ch?.consume()
                        ended = true
                        if (ch != null && ch.uptimeMillis - down.uptimeMillis < MIN_TOTAL_MS) {
                            vh.abort()
                            onTap()
                        } else {
                            vh.end()
                        }
                        break
                    }
                    ch.consume()
                    vh.move(origin[0] + ch.position, down.position.y - ch.position.y, cancelLift, sendLift)
                }
            } finally {
                if (!ended) vh.abort()
            }
        }
    }
}

/** \u6309\u7740\u65f6\u6574\u6761\u8f93\u5165\u680f\u53d8\u84dd(\u4e0a\u6ed1\u5230\u53d6\u6d88\u65f6\u53d8\u7ea2\u3001\u6ed1\u8fdb\u5361\u7247\u8981\u76f4\u63a5\u53d1\u9001\u65f6\u53d8\u7eff),\u4e2d\u95f4\u6ce2\u5f62\u548c\u300c\u677e\u5f00 \u586b\u5165\u300d;\u76d6\u5728\u73bb\u7483\u8f93\u5165\u680f\u4e0a\u3002 */
@Composable
internal fun VoiceBarCover(vh: VoiceHold, state: HoldToTalk.State, reduceMotion: Boolean, modifier: Modifier = Modifier) {
    val s = state as? HoldToTalk.State.Listening
    if (!vh.holding || s == null) return
    val c = OrbitTheme.colors
    val label = when {
        s.cancelArmed -> stringResource(R.string.voice_release_cancel)
        s.sendArmed -> stringResource(R.string.voice_release_send)
        s.live -> stringResource(R.string.voice_release_fill)
        else -> stringResource(R.string.voice_release_convert)
    }
    Row(
        modifier.clip(CircleShape).background(aimTone(s, c.accent)).testTag("voice-bar"),
        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        VoiceWave(s.level, flat = s.cancelArmed, reduceMotion = reduceMotion, color = c.onAccent)
        Text(label, style = BarLabel, color = c.onAccent, maxLines = 1)
    }
}

/** \u6ce2\u5f62:14 \u6839\u7ec6\u6761,\u9ad8\u4f4e\u8ddf\u7740\u97f3\u91cf\u8d70;\u5173\u4e86\u52a8\u753b\u65f6\u53ea\u8ddf\u97f3\u91cf,\u4e0d\u81ea\u5df1\u6446\u3002\u8f93\u5165\u680f\u548c\u60ac\u6d6e\u80f6\u56ca\u7684\u8bf4\u8bdd\u9762\u677f\u5171\u7528\u3002 */
@Composable
internal fun VoiceWave(level: Float, flat: Boolean, reduceMotion: Boolean, color: Color) {
    val loud by animateFloatAsState(if (flat) 0f else level.coerceIn(0f, 1f), if (reduceMotion) snap() else tween(120), label = "wave-level")
    val phase = if (reduceMotion || flat) 0f else rememberInfiniteTransition(label = "wave").animateFloat(
        0f, (2 * Math.PI).toFloat(), infiniteRepeatable(tween(1000, easing = LinearEasing), RepeatMode.Restart), label = "wave-phase",
    ).value
    Row(Modifier.height(22.dp), horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
        repeat(WAVE_BARS) { k ->
            val peak = 8f + kotlin.math.abs(kotlin.math.sin(k * 1.7f)) * 14f
            val swing = if (reduceMotion) 1f else 0.55f + 0.45f * kotlin.math.sin(phase + k * 0.9f)
            val h = if (flat) 4f else 5f + (peak - 5f) * (0.25f + 0.75f * loud) * swing
            Box(Modifier.width(3.dp).height(h.dp).background(color, OrbitShapes.Micro))
        }
    }
}

private const val WAVE_BARS = 14

/**
 * \u8f93\u5165\u680f\u4e0a\u65b9\u6d6e\u8d77\u7684\u90a3\u4e00\u5c42,\u4e0d\u5360\u5e03\u5c40(\u653e\u5728\u8f93\u5165\u680f\u524d\u9762\u3001\u9ad8\u5ea6\u7b97 0\u3001\u5f80\u4e0a\u753b):
 * \u6309\u7740\u65f6\u7684\u300c\u4e0a\u6ed1 \u53d1\u9001/\u53d6\u6d88\u300d\u63d0\u793a\u3001\u300c\u5728\u542c\u300d\u5361\u7247,\u4ee5\u53ca\u6ca1\u542c\u6e05\u4e4b\u7c7b\u7684\u8f7b\u63d0\u793a\u3002
 * [title] \u662f\u5361\u7247\u9876\u4e0a\u90a3\u53e5(\u5e73\u65f6\u300c\u5728\u542c\u300d,\u4efb\u52a1\u5728\u8dd1\u65f6\u300c\u63d2\u8bdd\u7ed9\u300e…\u300f\u300d)\u3002
 */
@Composable
internal fun VoiceFloat(vh: VoiceHold, state: HoldToTalk.State, title: String, backdrop: GlassBackdrop?, reduceMotion: Boolean) {
    val gap = with(LocalDensity.current) { 12.dp.roundToPx() }
    val listening = state as? HoldToTalk.State.Listening
    // \u5361\u7247\u6536\u8d77\u7684\u52a8\u753b\u91cc\u8fd8\u8981\u753b\u6700\u540e\u90a3\u4e00\u523b\u7684\u5185\u5bb9
    val last = remember { arrayOfNulls<HoldToTalk.State.Listening>(1) }
    if (listening != null) last[0] = listening
    Box(
        Modifier.fillMaxWidth().layout { m, cons ->
            val p = m.measure(cons.copy(minHeight = 0, maxHeight = Constraints.Infinity))
            layout(cons.maxWidth, 0) { p.place(0, -p.height - gap) }
        },
    ) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            val armed = listening?.cancelArmed == true
            AnimatedVisibility(vh.holding && listening != null, enter = fadeIn(tween(if (reduceMotion) 0 else 200)), exit = fadeOut(tween(if (reduceMotion) 0 else 150))) {
                CancelHint(armed, Modifier.padding(bottom = 14.dp))
            }
            AnimatedVisibility(
                listening != null,
                enter = if (reduceMotion) fadeIn(snap()) else
                    fadeIn(tween(200)) + slideInVertically(tween(200)) { it / 12 } + scaleIn(tween(200), initialScale = 0.98f),
                exit = fadeOut(tween(if (reduceMotion) 0 else 150)),
            ) {
                last[0]?.let { ListenCard(it, title, vh.engine, backdrop) { at -> vh.cardAt = at } }
            }
            val toast = vh.toast
            if (toast != null && listening == null) VoiceToast(toast)
        }
    }
}

/** \u300c\u4e0a\u6ed1 \u53d1\u9001/\u53d6\u6d88\u300d\u7684\u5c0f\u80f6\u56ca:\u5f80\u4e0a\u6ed1\u8fdb\u5361\u7247\u662f\u53d1\u9001\u3001\u518d\u6ed1\u8fc7\u5361\u7247\u5230\u8fd9\u91cc\u662f\u53d6\u6d88;\u6ed1\u5230\u8fd9\u91cc\u53d8\u7ea2\u5199\u300c\u677e\u5f00 \u53d6\u6d88\u300d\u3002 */
@Composable
private fun CancelHint(armed: Boolean, modifier: Modifier = Modifier) {
    val c = OrbitTheme.colors
    val shape = OrbitShapes.Card
    Row(
        modifier.floatShadow(c, shape).background(if (armed) c.bad else c.surface, shape)
            .padding(horizontal = 14.dp, vertical = 7.dp).testTag("voice-cancel-hint"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        val fg = if (armed) c.onAccent else c.ink2
        Icon(OrbitIcons.Up, null, Modifier.size(15.dp), tint = fg)
        Text(stringResource(if (armed) R.string.voice_release_cancel else R.string.voice_slide_send_cancel), style = HintText, color = fg)
    }
}

/**
 * \u300c\u5728\u542c\u300d\u5361\u7247:\u9876\u4e0a\u4e00\u4e2a\u7ea2\u70b9(\u5728\u5f55)\u3001\u8bf4\u7ed9\u8c01\u3001\u7528\u7684\u54ea\u4e2a\u8f6c\u6587\u5b57\u3001\u7528\u65f6;\u4e2d\u95f4\u5b9e\u65f6\u7684\u5b57(\u672b\u5c3e\u8fd8\u53ef\u80fd\u53d8\u7684\u51e0\u4e2a\u5b57\u6d45\u4e00\u4e9b);
 * \u5e95\u4e0b\u8bf4\u677e\u5f00\u4ee5\u540e\u4f1a\u600e\u6837,\u6700\u540e\u5341\u79d2\u5012\u6570\u3002\u4e0a\u6ed1\u5230\u53d6\u6d88\u65f6\u5b57\u5212\u6389\u3001\u8fb9\u6846\u53d8\u7ea2;\u6ed1\u8fdb\u5361\u7247\u8981\u76f4\u63a5\u53d1\u9001\u65f6\u8fb9\u6846\u53d8\u7eff\u3002
 * \u6392\u597d\u7248\u540e\u628a\u81ea\u5df1\u5728\u6839\u5e03\u5c40\u91cc\u7684\u4f4d\u7f6e\u4ea4\u7ed9 [onPlaced](\u624b\u6307\u843d\u5728\u5361\u7247\u91cc\u5c31\u662f\u76f4\u63a5\u53d1\u9001)\u3002
 */
@Composable
private fun ListenCard(
    s: HoldToTalk.State.Listening, title: String, engine: String, backdrop: GlassBackdrop?, onPlaced: (Rect) -> Unit,
) {
    val c = OrbitTheme.colors
    val shape = RoundedCornerShape(OrbitRadius.Bubble)
    GlassBar(
        Modifier.fillMaxWidth().testTag("voice-listen").onGloballyPositioned { onPlaced(it.boundsInRoot()) }
            .then(if (s.cancelArmed || s.sendArmed) Modifier.border(1.5.dp, aimTone(s, c.accent), shape) else Modifier),
        backdrop, shape,
    ) {
        Column(Modifier.weight(1f).padding(start = 10.dp, end = 10.dp, top = 8.dp, bottom = 6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RecDot(s)
                Text(title, Modifier.weight(1f, fill = false), style = HeadText, color = c.ink2, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (engine.isNotEmpty()) {
                    Text(
                        engine, Modifier.background(c.fill, OrbitShapes.Tile).padding(horizontal = 8.dp, vertical = 2.dp),
                        style = ChipText, color = c.ink2, maxLines = 1,
                    )
                }
                Spacer(Modifier.weight(1f))
                Text(ChatCopy.clock(s.elapsedMs), style = TimeText, color = c.ink3)
            }
            val heard = s.stable + s.tail
            val style = if (s.cancelArmed) ListenText.copy(textDecoration = TextDecoration.LineThrough) else ListenText
            val modifier = Modifier.fillMaxWidth().padding(top = 10.dp).heightIn(min = 54.dp).alpha(if (s.cancelArmed) 0.4f else 1f)
            if (heard.isEmpty()) {
                Text(
                    stringResource(if (s.live) R.string.voice_say_now else R.string.voice_recording), modifier,
                    style = style, color = c.ink3, maxLines = 6, overflow = TextOverflow.Ellipsis,
                )
            } else {
                HeardText(s.stable, s.tail, style, maxLines = 6, modifier)
            }
            Row(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                Text(
                    stringResource(if (s.live) R.string.voice_foot_live else R.string.voice_foot_convert),
                    Modifier.weight(1f), style = FootText, color = c.ink3, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                if (!s.unlimited) VoiceCopy.countdown(s.elapsedMs)?.let { Text(it, style = FootText, color = c.warn) }
            }
        }
    }
}

/** \u5361\u7247\u9876\u4e0a\u90a3\u4e2a\u70b9:\u5728\u5f55\u65f6\u84dd\u8272\u4e00\u5708\u4e00\u5708\u5f80\u5916;\u8981\u53d6\u6d88\u65f6\u53d8\u7ea2\u3001\u8981\u76f4\u63a5\u53d1\u9001\u65f6\u53d8\u7eff,\u90fd\u4e0d\u52a8\u3002 */
@Composable
private fun RecDot(s: HoldToTalk.State.Listening) {
    val c = OrbitTheme.colors
    val reduce = OrbitTheme.reduceMotion
    val armed = s.cancelArmed || s.sendArmed
    val halo = if (armed || reduce) 0f else rememberInfiniteTransition(label = "rec").animateFloat(
        0f, 1f, infiniteRepeatable(tween(600), RepeatMode.Reverse), label = "rec-halo",
    ).value
    val dot = aimTone(s, c.accent)
    val soft = c.accentSoft
    Box(
        Modifier.size(8.dp).drawBehind {
            if (halo > 0f) drawCircle(soft, radius = size.minDimension / 2 + 5.dp.toPx() * halo)
            drawCircle(dot)
        },
    )
}

/** \u843d\u70b9\u7684\u989c\u8272:\u53d6\u6d88\u7ea2\u3001\u76f4\u63a5\u53d1\u9001\u7eff,\u5176\u4f59 [idle]\u3002\u8f93\u5165\u680f\u3001\u5361\u7247\u8fb9\u6846\u548c\u5361\u7247\u4e0a\u7684\u70b9\u5171\u7528,\u548c\u53d6\u6d88\u4e00\u4e2a\u6837\u5f0f\u3002 */
@Composable
private fun aimTone(s: HoldToTalk.State.Listening, idle: Color): Color {
    val c = OrbitTheme.colors
    return when {
        s.cancelArmed -> c.bad
        s.sendArmed -> c.ok
        else -> idle
    }
}

/** \u8f93\u5165\u680f\u4e0a\u65b9\u7684\u4e00\u53e5\u8f7b\u63d0\u793a(\u6ca1\u542c\u6e05\u3001\u8bc6\u522b\u670d\u52a1\u5fd9……),\u4e00\u4f1a\u513f\u81ea\u5df1\u6d88\u5931\u3002 */
@Composable
private fun VoiceToast(text: String) {
    val c = OrbitTheme.colors
    Text(
        text,
        Modifier.background(c.ink.copy(alpha = 0.88f), OrbitShapes.Card).padding(horizontal = 16.dp, vertical = 9.dp).testTag("voice-toast"),
        style = ToastText, color = c.bg, maxLines = 2,
    )
}

/** \u670d\u52a1\u5546\u677e\u5f00\u540e\u5728\u8f6c:\u8f93\u5165\u6846\u91cc\u8f6c\u5708\u52a0\u300c\u8f6c\u6587\u5b57…\u300d\u3002 */
@Composable
internal fun VoiceConverting(modifier: Modifier = Modifier) {
    val c = OrbitTheme.colors
    Row(modifier.testTag("voice-converting"), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Spinner(Modifier.size(13.dp), spinning = !OrbitTheme.reduceMotion, track = c.accentSoft, head = c.accent)
        Text(stringResource(R.string.voice_converting), style = OrbitType.Body, color = c.ink2, maxLines = 1)
    }
}

/** \u80fd\u6309\u4f4f\u8bf4\u8bdd\u65f6\u7684\u7070\u5b57\uff1a\u5de6\u5bf9\u9f50,\u548c\u5149\u6807\u4f4d\u7f6e\u4e00\u81f4(\u8fd9\u884c\u7b2c\u4e00\u8eab\u4efd\u662f\u6587\u672c\u6846)\u3002 */
@Composable
internal fun VoicePlaceholder(mode: ComposerMode, modifier: Modifier = Modifier) {
    val c = OrbitTheme.colors
    Row(modifier.fillMaxWidth()) {
        Text(ChatCopy.voicePlaceholder(mode), style = OrbitType.Body, color = c.ink3, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** \u6309\u7740\u8bf4\u8bdd\u65f6\u5bf9\u8bdd\u5185\u5bb9\u865a\u5316\u53d8\u6de1,\u6ce8\u610f\u529b\u5728\u5361\u7247\u4e0a;\u5b89\u5353 12 \u4ee5\u4e0b\u53ea\u53d8\u6de1\u3002 */
@Composable
internal fun Modifier.voiceDim(on: Boolean, reduceMotion: Boolean): Modifier {
    val p by animateFloatAsState(if (on) 1f else 0f, if (reduceMotion) snap() else tween(250), label = "voice-dim")
    if (p == 0f) return this
    return graphicsLayer {
        alpha = 1f - 0.55f * p
        if (GlassBlurSupported) {
            val r = 1.5.dp.toPx() * p
            renderEffect = if (r >= 0.5f) BlurEffect(r, r, TileMode.Clamp) else null
        }
    }
}

/** \u300c\u8fd8\u4e0d\u80fd\u8bed\u97f3\u8f93\u5165\u300d(\u300c\u53bb\u9009\u300d\u5230\u8bbe\u7f6e\u91cc\u9009\u8f6c\u6587\u5b57)\u548c\u5f55\u97f3\u6743\u9650\u7684\u8bf4\u660e(\u300c\u53bb\u8bbe\u7f6e\u300d\u5230\u7cfb\u7edf\u91cc Orbit \u7684\u6743\u9650\u9875)\u3002 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun VoiceSheetHost(vh: VoiceHold, onPickSpeech: () -> Unit) {
    val sheet = vh.sheet ?: return
    val c = OrbitTheme.colors
    val context = LocalContext.current
    val title: String
    val body: String
    val action: String
    val go: () -> Unit
    when (sheet) {
        is VoiceSheet.Unavailable -> {
            title = stringResource(R.string.voice_unavailable_title)
            body = VoiceCopy.unavailable(sheet.why)
            action = stringResource(R.string.voice_go_pick)
            go = onPickSpeech
        }
        is VoiceSheet.ServicePermission -> {
            val service = sheet.service
            title = stringResource(R.string.voice_service_permission_title)
            body = stringResource(R.string.voice_service_permission_body, service.label)
            action = stringResource(R.string.voice_permission_open)
            // Orbit \u4e0d\u80fd\u66ff\u522b\u7684\u5e94\u7528\u7533\u8bf7\u6743\u9650,\u53ea\u80fd\u5e26\u7528\u6237\u5230\u5b83\u7684\u8bbe\u7f6e\u9875\u3002\u56de\u6765\u4e4b\u540e\u4e0d\u81ea\u5df1\u91cd\u65b0\u5f55\u97f3:\u4e0b\u6b21\u6309\u4f4f\u65f6\u518d\u8bd5\u3002
            // \u8fd9\u4e00\u9875\u6253\u4e0d\u5f00\u65f6(\u6709\u7684\u7cfb\u7edf\u4e0d\u8ba9\u770b\u67d0\u4e9b\u5e94\u7528\u7684\u8be6\u60c5)\u544a\u8bc9\u7528\u6237\u5230\u54ea\u91cc\u627e
            go = {
                try {
                    context.startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", service.packageName, null))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                } catch (_: RuntimeException) {
                    vh.toast = tr(R.string.voice_service_settings_failed, service.label)
                }
            }
        }
        VoiceSheet.Permission, VoiceSheet.MicBlocked -> {
            val blocked = sheet == VoiceSheet.MicBlocked
            title = stringResource(if (blocked) R.string.voice_mic_blocked_title else R.string.voice_permission_title)
            body = stringResource(if (blocked) R.string.voice_mic_blocked_body else R.string.voice_permission_body)
            action = stringResource(R.string.voice_permission_open)
            go = {
                context.startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }
        }
    }
    ModalBottomSheet(
        onDismissRequest = { vh.sheet = null },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = c.surface,
        shape = OrbitShapes.SheetTop,
    ) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 20.dp, end = 20.dp, bottom = 18.dp).testTag("voice-sheet")) {
            Text(title, style = OrbitType.Title, color = c.ink)
            Text(body, Modifier.padding(top = 8.dp), style = SheetBody, color = c.ink2)
            Row(Modifier.fillMaxWidth().padding(top = 18.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OrbitButton(stringResource(R.string.ok_got_it), { vh.sheet = null }, Modifier.weight(1f), kind = ButtonKind.Tonal, size = ButtonSize.Medium)
                OrbitButton(action, { vh.sheet = null; go() }, Modifier.weight(1f), size = ButtonSize.Medium)
            }
        }
    }
}

private val BarLabel = OrbitType.Value.copy(fontWeight = FontWeight.Medium)
private val HintText = OrbitType.Label
private val HeadText = OrbitType.Hint
private val ChipText = OrbitType.Micro
private val TimeText = OrbitType.Hint.copy(fontFeatureSettings = "tnum")
private val ListenText = OrbitType.Title
private val FootText = OrbitType.Hint
private val ToastText = OrbitType.Caption
private val SheetBody = OrbitType.Body
