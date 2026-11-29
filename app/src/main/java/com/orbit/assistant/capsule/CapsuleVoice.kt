package com.orbit.assistant.capsule

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.SystemClock
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.orbit.assistant.R
import com.orbit.assistant.i18n.tr
import com.orbit.assistant.chat.ui.ChatCopy
import com.orbit.assistant.chat.ui.Spinner
import com.orbit.assistant.voice.ui.VoiceCopy
import com.orbit.assistant.voice.ui.VoiceWave
import com.orbit.assistant.ui.theme.OrbitIcons
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.voice.HoldToTalk
import com.orbit.assistant.voice.SpeechEngineSpec
import com.orbit.assistant.voice.VoiceSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * \u60ac\u6d6e\u80f6\u56ca\u957f\u6309\u8bf4\u8bdd:\u677e\u5f00\u65f6\u624b\u6307\u843d\u5728\u54ea([CapsuleVoice.drop])\u3001\u53d1\u51fa\u540e\u80f6\u56ca\u4e0a\u95ea\u7684\u90a3\u53e5([CapsuleVoice.sent]),
 * \u4e00\u6b21\u8bf4\u8bdd\u7684\u4f1a\u8bdd\u548c\u754c\u9762\u72b6\u6001([CapsuleTalk],\u72b6\u6001\u673a\u7528\u548c\u8f93\u5165\u680f\u540c\u4e00\u4e2a [HoldToTalk]),
 * \u548c\u6309\u4f4f\u65f6\u6d6e\u5728\u80f6\u56ca\u65c1\u8fb9\u7684\u9762\u677f([CapsuleVoicePanel]:\u8bf4\u7ed9\u8c01\u3001\u5b9e\u65f6\u7684\u5b57\u3001\u6ce2\u5f62,\u300c\u53d6\u6d88\u300d\u300c\u6539\u4e00\u6539\u300d\u4e24\u4e2a\u843d\u70b9)\u3002
 * \u8bf4\u5b8c\u4ea4\u7ed9\u8c01\u3001\u600e\u4e48\u53d1\u7531 [CapsuleController] \u5b9a(\u548c\u53cc\u51fb\u53d1\u5c4f\u5e55\u540c\u4e00\u5957\u627e\u76ee\u6807)\u3002
 */
object CapsuleVoice {
    /** \u677e\u5f00\u65f6:\u76f4\u63a5\u53d1\u51fa\u3001\u6253\u5f00\u5361\u7247\u63a5\u7740\u6539\u3001\u4e22\u6389\u3002 */
    enum class Drop { Send, Edit, Cancel }

    /** \u80f6\u56ca\u4e0a\u95ea\u7684\u90a3\u53e5\u91cc\u6700\u591a\u5e26\u51e0\u4e2a\u5b57\u3002 */
    private const val SENT_CHARS = 12

    /**
     * \u624b\u6307\u5728\u5c4f\u5e55\u4e0a\u7684\u4f4d\u7f6e ([x],[y]) \u843d\u5728\u54ea:\u4e24\u4e2a\u5706\u5404\u81ea\u5916\u6269 [slopPx] \u7b97\u547d\u4e2d,\u5176\u4f59\u662f\u53d1\u9001\u3002
     * \u5706\u8fd8\u6ca1\u6392\u597d\u7248(\u7a7a\u7684)\u65f6\u4e0d\u7b97\u547d\u4e2d,\u514d\u5f97\u9762\u677f\u521a\u51fa\u6765\u90a3\u4e00\u4e0b\u8bef\u5224\u3002
     */
    fun drop(x: Float, y: Float, cancel: Rect, edit: Rect, slopPx: Int): Drop {
        fun Rect.hit() = !isEmpty && x >= left - slopPx && x <= right + slopPx && y >= top - slopPx && y <= bottom + slopPx
        return when {
            cancel.hit() -> Drop.Cancel
            edit.hit() -> Drop.Edit
            else -> Drop.Send
        }
    }

    /** \u53d1\u51fa\u540e\u80f6\u56ca\u4e0a\u90a3\u53e5:\u63d2\u8bdd\u3001\u56de\u7b54\u8fd8\u662f\u53d1\u51fa,\u540e\u9762\u5e26\u8bf4\u7684\u8bdd\u7684\u524d\u51e0\u4e2a\u5b57\u3002 */
    fun sent(kind: CardInputKind, text: String): String {
        val head = text.trim().let { if (it.length > SENT_CHARS) it.take(SENT_CHARS) + "…" else it }
        return when (kind) {
            CardInputKind.Steer -> tr(R.string.capsule_voice_steered, head)
            CardInputKind.Answer -> tr(R.string.capsule_voice_answered, head)
            CardInputKind.Continue, CardInputKind.Start -> tr(R.string.capsule_voice_sent, head)
        }
    }

    /** \u9762\u677f\u9876\u4e0a\u90a3\u53e5:\u8bf4\u7ed9\u8c01\u3002\u548c\u5361\u7247\u8f93\u5165\u6846\u4ea4\u7ed9\u8c01\u4e00\u81f4;\u6ca1\u6709\u8f93\u5165\u6846(\u8981\u4f60\u63a5\u7ba1\u3001\u540c\u610f)\u6216\u5f00\u65b0\u5bf9\u8bdd\u65f6\u662f\u300c\u5728\u542c\u300d\u3002 */
    fun title(card: CardView?): String {
        val input = card?.let(CapsuleCards::input)?.kind ?: return tr(R.string.voice_listening)
        val goal = when (card) {
            is CardView.Detail -> card.run.run.goal
            is CardView.Chat -> card.run?.run?.goal ?: card.title.takeIf { card.target != null }
            is CardView.Kept -> null
        }?.takeIf { it.isNotBlank() }
        return when (input) {
            CardInputKind.Steer -> goal?.let { tr(R.string.voice_steer_to, it) } ?: tr(R.string.voice_listening)
            CardInputKind.Answer -> tr(R.string.capsule_voice_answer_title)
            CardInputKind.Continue, CardInputKind.Start -> goal?.let { tr(R.string.capsule_voice_continue_title, it) } ?: tr(R.string.voice_listening)
        }
    }
}

/**
 * \u677e\u5f00\u540e\u7b49\u7ed3\u679c:\u5230 [ms] \u8fd8\u6ca1\u6709\u4eba\u53d6\u6d88\u5c31\u8c03 [onTimeout]\u3002
 * [arm] \u91cd\u65b0\u8ba1\u65f6(\u4e0a\u4e00\u6b21\u4f5c\u5e9f);\u4f1a\u8bdd\u4ea4\u51fa\u7ed3\u679c\u3001\u91cd\u65b0\u6309\u4f4f\u3001\u9762\u677f\u6536\u8d77\u65f6 [cancel]\u3002
 * \u5355\u72ec\u62ce\u51fa\u6765\u662f\u4e3a\u4e86\u80fd\u6d4b:\u5f15\u64ce\u5361\u4f4f\u65f6\u9762\u677f\u4e00\u5b9a\u8981\u81ea\u5df1\u6536\u6389\u3002
 */
internal class VoiceWait(private val scope: CoroutineScope, private val onTimeout: () -> Unit) {
    private var job: Job? = null

    fun arm(ms: Long) {
        cancel()
        job = scope.launch {
            delay(ms)
            onTimeout()
        }
    }

    fun cancel() {
        job?.cancel()
        job = null
    }
}

/**
 * \u80f6\u56ca\u4e0a\u4e00\u6b21\u8bf4\u8bdd:\u5f00\u4f1a\u8bdd([begin])\u3001\u6536\u4e8b\u4ef6\u3001\u6309\u7740\u65f6\u63a8\u8ba1\u65f6\u3001\u624b\u6307\u79fb\u52a8\u65f6\u7b97\u843d\u70b9([move])\u3001\u677e\u5f00([finish])\u3002
 * \u7528\u624b\u6307\u6309\u7740\u65f6([byTouch])\u843d\u70b9\u8ddf\u7740\u624b\u6307;\u8bfb\u5c4f\u7684\u300c\u8bf4\u8bdd\u300d\u6ca1\u6709\u624b\u6307,\u53ea\u4f1a\u53d1\u51fa\u3002\u8bf4\u5b8c([HoldToTalk.State.Done]\u3001
 * [HoldToTalk.State.Problem])\u4ea4\u7ed9 [onResult],\u8fde\u540c\u677e\u5f00\u65f6\u7684\u843d\u70b9\u3002\u624b\u8fd8\u6309\u7740\u65f6\u4f1a\u8bdd\u5148\u7ed3\u675f\u4e86,\u7ed3\u679c\u7531 [HoldToTalk] \u7559\u7740,
 * \u7b49\u624b\u6307\u79bb\u5f00\u6309\u90a3\u65f6\u7684\u843d\u70b9\u5904\u7406(\u53d6\u6d88\u5c31\u4e22\u6389\u3001\u6539\u4e00\u6539\u6253\u5f00\u5361\u7247\u3001\u5176\u4f59\u53d1\u51fa);\u8bfb\u5c4f\u6ca1\u6709\u624b\u6307,\u4f1a\u8bdd\u4e00\u7ed3\u675f\u5c31\u5f53\u300c\u53d1\u51fa\u300d\u3002
 * \u677e\u5f00\u540e\u5728\u8f6c\u3001\u624b\u6307\u53c8\u6309\u4e0b:\u65e7\u7684\u90a3\u6bb5\u4e0d\u8981\u4e86,\u91cd\u65b0\u5f00\u59cb\u542c\u3002\u53ea\u5728\u4e3b\u7ebf\u7a0b\u7528\u3002
 */
internal class CapsuleTalk(
    private val context: Context,
    private val voice: () -> VoiceSource,
    private val scope: CoroutineScope,
    private val onResult: (CapsuleVoice.Drop, HoldToTalk.State) -> Unit,
) {
    /** [begin] \u7684\u7ed3\u679c:\u5f00\u59cb\u4e86,\u6216\u8005\u4e3a\u4ec0\u4e48\u6ca1\u5f00\u59cb\u3002 */
    sealed interface Begin {
        data object Started : Begin
        data object NoPermission : Begin
        data class Unavailable(val why: SpeechEngineSpec.Why) : Begin
    }

    // \u300c\u592a\u77ed\u300d\u4ece\u624b\u6307\u6309\u4e0b\u7b97:\u5f00\u59cb\u542c\u65f6\u5df2\u7ecf\u6309\u4e86 HOLD_MS,\u72b6\u6001\u673a\u53ea\u518d\u6570\u5269\u4e0b\u7684
    val hold = HoldToTalk(clock = SystemClock::elapsedRealtime, maxMs = MAX_MS, minMs = MIN_TOTAL_MS - HOLD_MS)

    /** \u9762\u677f\u5728\u663e\u793a(\u6309\u7740\u3001\u6216\u677e\u5f00\u540e\u5728\u8f6c)\u3002 */
    var active by mutableStateOf(false)
        private set
    /** \u5df2\u677e\u5f00(\u6216\u8bfb\u5c4f\u7684\u300c\u53d1\u51fa\u300d),\u5728\u7b49\u5b57\u3002 */
    var released by mutableStateOf(false)
        private set
    var byTouch by mutableStateOf(true)
        private set
    var aim by mutableStateOf(CapsuleVoice.Drop.Send)
        private set
    var title by mutableStateOf("")
    var engine by mutableStateOf("")
        private set

    /** \u4e24\u4e2a\u843d\u70b9\u5728\u5c4f\u5e55\u4e0a\u7684\u4f4d\u7f6e,\u9762\u677f\u6392\u597d\u7248\u540e\u62a5\u4e0a\u6765\u3002 */
    var cancelAt = Rect.Zero
    var editAt = Rect.Zero

    private var drop: CapsuleVoice.Drop? = null
    private var collector: Job? = null
    private var ticker: Job? = null
    private var watcher: Job? = null
    /** \u677e\u5f00\u540e\u7b49\u7ed3\u679c\u7684\u515c\u5e95,\u89c1 [armWatchdog];[waitMs] \u6309\u8fd9\u6b21\u7528\u7684\u5f15\u64ce\u5b9a\u3002 */
    private val watchdog = VoiceWait(scope) {
        if (!active || !released) return@VoiceWait
        val at = drop ?: aim
        abort()
        onResult(at, HoldToTalk.State.Problem(null))
    }
    private var waitMs = WAIT_PROVIDER_MS
    private var startedAt = 0L

    /** \u80fd\u4e0d\u80fd\u7528\u3001\u6709\u6ca1\u6709\u5f55\u97f3\u6743\u9650:\u90fd\u884c\u624d\u5f00\u59cb\u542c\u3002\u80f6\u56ca\u4e0d\u662f Activity,\u5f39\u4e0d\u4e86\u7cfb\u7edf\u7684\u6743\u9650\u6846\u3002 */
    fun begin(title: String, byTouch: Boolean): Begin {
        if (active && !released) return Begin.Started
        val source = voice()
        val spec = source.spec()
        if (spec is SpeechEngineSpec.Unavailable) return Begin.Unavailable(spec.why)
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return Begin.NoPermission
        // \u4e0a\u4e00\u6bb5\u677e\u5f00\u540e\u8fd8\u5728\u8f6c(\u670d\u52a1\u5546\u5361\u4f4f\u3001\u6216\u81ea\u5e26\u8bc6\u522b\u5728\u6536\u5c3e):\u7528\u6237\u91cd\u65b0\u6309,\u4e0a\u4e00\u6bb5\u4e0d\u8981\u4e86;\u4f1a\u8bdd\u7531 press \u53d6\u6d88
        if (active) stop()
        hold.reset()
        val session = source.start()
        this.title = title
        this.byTouch = byTouch
        engine = VoiceCopy.engine(spec)
        waitMs = when (spec) {
            is SpeechEngineSpec.System -> WAIT_SYSTEM_MS
            is SpeechEngineSpec.Provider -> WAIT_PROVIDER_MS
            else -> WAIT_STREAM_MS
        }
        aim = CapsuleVoice.Drop.Send
        drop = null
        released = false
        cancelAt = Rect.Zero
        editAt = Rect.Zero
        startedAt = SystemClock.elapsedRealtime()
        hold.press(session)
        active = true
        collector = scope.launch { session.events.collect { hold.onEvent(it) } }
        watcher = scope.launch {
            hold.state.collect { s ->
                // \u8bfb\u5c4f\u6ca1\u6709\u624b\u6307\u53ef\u7b49:\u4f1a\u8bdd\u81ea\u5df1\u7ed3\u675f\u4e86\u5c31\u5f53\u6309\u4e86\u300c\u53d1\u51fa\u300d
                if (s is HoldToTalk.State.Listening && s.ended && !this@CapsuleTalk.byTouch) finish(CapsuleVoice.Drop.Send)
                if (s is HoldToTalk.State.Done || s is HoldToTalk.State.Problem) {
                    val d = drop ?: aim
                    stop()
                    hold.reset()
                    onResult(d, s)
                }
            }
        }
        ticker = scope.launch {
            while (active && !released) {
                delay(TICK_MS)
                // \u5230\u70b9\u6309\u6b64\u523b\u7684\u843d\u70b9\u6536\u5c3e(\u72b6\u6001\u673a\u5230\u70b9\u4e5f\u4f1a\u81ea\u5df1\u677e\u5f00,\u4f46\u5b83\u4e0d\u77e5\u9053\u843d\u70b9)
                val unlimited = (hold.state.value as? HoldToTalk.State.Listening)?.unlimited == true
                if (!unlimited && SystemClock.elapsedRealtime() - startedAt >= MAX_MS) finish(aim) else hold.tick()
            }
        }
        return Begin.Started
    }

    /** \u624b\u6307\u79fb\u5230\u4e86\u5c4f\u5e55\u4e0a\u7684 ([x],[y])\u3002 */
    fun move(x: Float, y: Float, slopPx: Int) {
        if (!active || released || !byTouch) return
        aim = CapsuleVoice.drop(x, y, cancelAt, editAt, slopPx)
        // \u72b6\u6001\u673a\u4e5f\u8981\u77e5\u9053\u624b\u6307\u5728\u4e0d\u5728\u53d6\u6d88\u4e0a:\u4f1a\u8bdd\u5728\u6309\u7740\u65f6\u51fa\u9519,\u505c\u5728\u53d6\u6d88\u4e0a\u5c31\u4e0d\u63d0\u793a
        hold.armCancel(aim == CapsuleVoice.Drop.Cancel)
    }

    /** \u677e\u5f00(\u6216\u8bfb\u5c4f\u7684\u300c\u53d1\u51fa\u300d):\u53d6\u6d88\u5c31\u4e22\u6389,\u5426\u5219\u6536\u5c3e\u7b49\u5b57\u3002 */
    fun finish(at: CapsuleVoice.Drop) {
        if (!active || released) return
        if (at == CapsuleVoice.Drop.Cancel) {
            abort()
            return
        }
        aim = at
        drop = at
        released = true
        hold.armCancel(false)
        hold.release()
        armWatchdog()
    }

    /**
     * \u677e\u5f00\u540e\u7684\u515c\u5e95:\u5f15\u64ce\u81ea\u5df1\u7684\u6536\u5c3e\u65f6\u9650(\u81ea\u5e26\u8bc6\u522b 2 \u79d2,\u6d41\u5f0f\u8fde\u63a5\u52a0\u6536\u5c3e\u7ea6 20 \u79d2,\u6574\u6bb5\u8f6c\u5199 30 \u79d2)\u4e4b\u5916\u518d\u7559\u4e00\u70b9\u4f59\u91cf,
     * \u5230\u70b9\u8fd8\u6ca1\u4ea4\u51fa\u7ed3\u679c\u5c31\u6536\u8d77\u9762\u677f\u3001\u5f53\u6ca1\u542c\u6e05\u3002\u4f1a\u8bdd\u5361\u4f4f\u65f6\u9762\u677f\u4e0d\u4f1a\u4e00\u76f4\u505c\u5728\u300c\u8f6c\u6587\u5b57…\u300d\u7559\u5728\u5c4f\u5e55\u4e0a\u3002
     */
    private fun armWatchdog() {
        if (!active || !released) return
        watchdog.arm(waitMs)
    }

    /** \u8fd9\u4e00\u6bb5\u4e0d\u8981\u4e86(\u62d6\u5230\u53d6\u6d88\u3001\u80f6\u56ca\u88ab\u62c6\u3001\u89e6\u6478\u88ab\u7cfb\u7edf\u6536\u8d70)\u3002\u53ef\u4ee5\u91cd\u590d\u8c03\u3002 */
    fun abort() {
        stop()
        hold.dispose()
    }

    private fun stop() {
        active = false
        released = false
        drop = null
        ticker?.cancel()
        ticker = null
        watcher?.cancel()
        watcher = null
        collector?.cancel()
        collector = null
        watchdog.cancel()
    }

    companion object {
        /** \u6309\u4f4f\u4e0d\u52a8\u8fd9\u4e48\u4e45\u624d\u7b97\u957f\u6309(\u6beb\u79d2)\u3002 */
        const val HOLD_MS = 400L
        /** \u4ece\u624b\u6307\u6309\u4e0b\u7b97,\u4e0d\u5230\u8fd9\u4e48\u4e45\u677e\u5f00\u5c31\u5f53\u6ca1\u542c\u6e05\u3002 */
        const val MIN_TOTAL_MS = 500L
        const val MAX_MS = 60_000L
        private const val TICK_MS = 100L
        /** \u677e\u5f00\u540e\u7b49\u7ed3\u679c\u7684\u4e0a\u9650,\u5728\u5f15\u64ce\u81ea\u5df1\u7684\u6536\u5c3e\u65f6\u9650\u4e0a\u5404\u7559\u4e00\u70b9\u4f59\u91cf(\u89c1 [armWatchdog])\u3002 */
        private const val WAIT_SYSTEM_MS = 8_000L
        private const val WAIT_STREAM_MS = 25_000L
        private const val WAIT_PROVIDER_MS = 35_000L
    }
}

/** \u9762\u677f\u548c\u4e24\u4e2a\u5706\u79bb\u80f6\u56ca\u591a\u8fdc\u3001\u5f7c\u6b64\u591a\u8fdc;\u4e24\u4e2a\u5706\u591a\u5927\u3002 */
private val PanelGap = 16.dp
private val TargetsGap = 18.dp
private val TargetSize = 62.dp
private val PanelShape = RoundedCornerShape(24.dp)
private val HeadText = TextStyle(fontSize = 12.5.sp, lineHeight = 17.sp)
private val TimeText = TextStyle(fontSize = 12.5.sp, lineHeight = 17.sp, fontFeatureSettings = "tnum")
private val ChipText = TextStyle(fontSize = 11.5.sp, lineHeight = 15.sp)
private val SaidText = TextStyle(fontSize = 17.5.sp, lineHeight = 26.sp)
private val FootText = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, textAlign = TextAlign.Center)
private val TargetText = TextStyle(
    fontSize = 12.5.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium,
    shadow = Shadow(Color.Black.copy(alpha = 0.4f), Offset(0f, 1f), 3f),
)
/** \u80cc\u540e\u7684 App \u7a0d\u5fae\u538b\u6697,\u6ce8\u610f\u529b\u5728\u9762\u677f\u4e0a\u3002 */
private const val DIM = 0.28f

/**
 * \u6309\u4f4f\u80f6\u56ca\u8bf4\u8bdd\u65f6\u6574\u5c4f\u7684\u90a3\u4e00\u5c42(\u4e0d\u63a5\u89e6\u6478):\u80cc\u540e\u7a0d\u5fae\u538b\u6697,\u9762\u677f\u8d34\u7740\u80f6\u56ca([anchorTop]..[anchorBottom],\u5c4f\u5e55\u7eb5\u5750\u6807)\u90a3\u4e00\u8fb9,
 * \u653e\u5f97\u4e0b\u5c31\u5728\u80f6\u56ca\u4e0a\u9762,\u5426\u5219\u5728\u4e0b\u9762;\u4e24\u4e2a\u843d\u70b9\u5728\u9762\u677f\u5916\u4fa7(\u79bb\u80f6\u56ca\u66f4\u8fdc),\u624b\u6307\u62d6\u8fc7\u53bb\u3002
 * [insetTop]/[insetBottom] \u662f\u72b6\u6001\u680f\u3001\u5e95\u90e8\u624b\u52bf\u6761\u5360\u7684\u9ad8\u5ea6\u3002\u4e24\u4e2a\u5706\u6392\u597d\u7248\u540e\u628a\u5c4f\u5e55\u4e0a\u7684\u4f4d\u7f6e\u62a5\u7ed9 [talk]\u3002
 */
@Composable
internal fun CapsuleVoicePanel(talk: CapsuleTalk, anchorTop: Int, anchorBottom: Int, insetTop: Int, insetBottom: Int) {
    if (!talk.active) return
    val c = OrbitTheme.colors
    val state by talk.hold.state.collectAsState()
    val view = LocalView.current
    val dim by animateFloatAsState(DIM, if (OrbitTheme.reduceMotion) snap() else tween(200), label = "voice-dim")
    var below by remember { mutableStateOf(false) }
    // \u5706\u5728\u5c4f\u5e55\u4e0a\u7684\u4f4d\u7f6e:\u7a97\u53e3\u5185\u5750\u6807\u52a0\u4e0a\u7a97\u53e3\u5728\u5c4f\u5e55\u4e0a\u7684\u4f4d\u7f6e
    fun Rect.onScreen(): Rect {
        val at = IntArray(2).also(view::getLocationOnScreen)
        return translate(Offset(at[0].toFloat(), at[1].toFloat()))
    }
    Layout(
        content = {
            Targets(talk, show = talk.byTouch && !talk.released) { cancel, edit ->
                talk.cancelAt = cancel.onScreen()
                talk.editAt = edit.onScreen()
            }
            Panel(talk, state, below)
        },
        modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = dim)).testTag("capsule-voice"),
    ) { measurables, cons ->
        val loose = cons.copy(minWidth = 0, minHeight = 0)
        val targets = measurables[0].measure(loose)
        val panel = measurables[1].measure(loose)
        val gap = PanelGap.roundToPx()
        val between = TargetsGap.roundToPx()
        val total = targets.height + between + panel.height
        val top = insetTop + gap
        val bottom = cons.maxHeight - insetBottom - gap
        // \u80f6\u56ca\u4e0a\u9762\u653e\u5f97\u4e0b\u5c31\u653e\u4e0a\u9762(\u4e24\u4e2a\u5706\u5728\u6700\u4e0a),\u5426\u5219\u653e\u4e0b\u9762(\u4e24\u4e2a\u5706\u5728\u6700\u4e0b)
        val goBelow = anchorTop - gap - total < top
        if (goBelow != below) below = goBelow
        val groupTop = (if (goBelow) anchorBottom + gap else anchorTop - gap - total)
            .coerceAtMost(bottom - total).coerceAtLeast(top)
        layout(cons.maxWidth, cons.maxHeight) {
            if (goBelow) {
                panel.place((cons.maxWidth - panel.width) / 2, groupTop)
                targets.place((cons.maxWidth - targets.width) / 2, groupTop + panel.height + between)
            } else {
                targets.place((cons.maxWidth - targets.width) / 2, groupTop)
                panel.place((cons.maxWidth - panel.width) / 2, groupTop + targets.height + between)
            }
        }
    }
}

/** \u300c\u53d6\u6d88\u300d\u300c\u6539\u4e00\u6539\u300d\u4e24\u4e2a\u5706;\u624b\u6307\u79fb\u4e0a\u53bb\u7684\u90a3\u4e2a\u653e\u5927\u3001\u53d8\u8272\u3002\u677e\u5f00\u540e\u5728\u8f6c\u65f6\u85cf\u8d77\u6765(\u4f4d\u7f6e\u7167\u6837\u7559\u7740,\u9762\u677f\u4e0d\u8df3)\u3002 */
@Composable
private fun Targets(talk: CapsuleTalk, show: Boolean, onPlaced: (Rect, Rect) -> Unit) {
    // \u4e24\u4e2a\u5706\u5404\u81ea\u6392\u597d\u7248\u7684\u4f4d\u7f6e(\u7a97\u53e3\u5185\u5750\u6807);\u4e24\u4e2a\u90fd\u6709\u4e86\u624d\u62a5
    val at = remember { arrayOf(Rect.Zero, Rect.Zero) }
    Row(
        Modifier.alpha(if (show) 1f else 0f),
        horizontalArrangement = Arrangement.spacedBy(56.dp),
    ) {
        Target(OrbitIcons.Close, stringResource(R.string.capsule_voice_cancel), hot = show && talk.aim == CapsuleVoice.Drop.Cancel, bad = true) {
            at[0] = it
            if (!at[1].isEmpty) onPlaced(at[0], at[1])
        }
        Target(OrbitIcons.Edit, stringResource(R.string.capsule_voice_edit), hot = show && talk.aim == CapsuleVoice.Drop.Edit, bad = false) {
            at[1] = it
            if (!at[0].isEmpty) onPlaced(at[0], at[1])
        }
    }
}

@Composable
private fun Target(icon: ImageVector, label: String, hot: Boolean, bad: Boolean, onPlaced: (Rect) -> Unit) {
    val c = OrbitTheme.colors
    val scale by animateFloatAsState(if (hot) 1.18f else 1f, if (OrbitTheme.reduceMotion) snap() else tween(150), label = "target")
    val fill = when {
        !hot -> c.surface.copy(alpha = 0.95f)
        bad -> c.bad
        else -> c.accent
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(
            Modifier.size(TargetSize)
                .onGloballyPositioned { onPlaced(it.boundsInWindow()) }
                .graphicsLayer { scaleX = scale; scaleY = scale }
                .glass(c, CircleShape, need = false)
                .background(fill, CircleShape)
                .testTag(if (bad) "capsule-voice-cancel" else "capsule-voice-edit"),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, Modifier.size(24.dp), tint = if (hot) c.onAccent else c.ink)
        }
        Text(label, style = TargetText, color = Color.White, maxLines = 1)
    }
}

/** \u9762\u677f:\u9876\u4e0a\u5728\u5f55\u7684\u70b9\u3001\u8bf4\u7ed9\u8c01\u3001\u7528\u7684\u54ea\u4e2a\u8f6c\u6587\u5b57\u3001\u7528\u65f6;\u4e2d\u95f4\u5b9e\u65f6\u7684\u5b57;\u6ce2\u5f62;\u5e95\u4e0b\u677e\u5f00\u4f1a\u600e\u6837\u3002 */
@Composable
private fun Panel(talk: CapsuleTalk, state: HoldToTalk.State, below: Boolean) {
    val c = OrbitTheme.colors
    val listening = state as? HoldToTalk.State.Listening
    val converting = talk.released || state is HoldToTalk.State.Converting
    val aim = if (converting) CapsuleVoice.Drop.Send else talk.aim
    val cancel = aim == CapsuleVoice.Drop.Cancel
    val edit = aim == CapsuleVoice.Drop.Edit
    Column(
        Modifier.padding(horizontal = 14.dp).widthIn(max = 520.dp).fillMaxWidth()
            .glass(c, PanelShape, need = false)
            .then(if (cancel) Modifier.border(1.5.dp, c.bad, PanelShape) else Modifier)
            .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 14.dp)
            .testTag("capsule-voice-panel"),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val dot = when {
                cancel -> c.bad
                edit || converting -> c.ink2
                else -> c.accent
            }
            Box(Modifier.size(8.dp).drawBehind { drawCircle(dot) })
            Text(talk.title, Modifier.weight(1f, fill = false), style = HeadText, color = c.ink2, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (talk.engine.isNotEmpty()) {
                Text(
                    talk.engine, Modifier.background(c.fill, RoundedCornerShape(7.dp)).padding(horizontal = 8.dp, vertical = 2.dp),
                    style = ChipText, color = c.ink2, maxLines = 1,
                )
            }
            Spacer(Modifier.weight(1f))
            listening?.let { Text(ChatCopy.clock(it.elapsedMs), style = TimeText, color = c.ink3) }
        }
        val heard = listening?.let { it.stable + it.tail }.orEmpty()
        val ghost = when {
            converting -> ""
            listening?.live == true -> stringResource(R.string.voice_say_now)
            else -> stringResource(R.string.voice_recording)
        }
        if (converting && heard.isEmpty()) {
            Row(
                Modifier.fillMaxWidth().padding(top = 10.dp).heightIn(min = 52.dp).testTag("capsule-voice-converting"),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            ) {
                Spinner(Modifier.size(15.dp), spinning = !OrbitTheme.reduceMotion, track = c.accentSoft, head = c.accent)
                Text(stringResource(R.string.voice_converting), style = SaidText, color = c.ink2, maxLines = 1)
            }
        } else {
            val style = if (cancel) SaidText.copy(textDecoration = TextDecoration.LineThrough) else SaidText
            val modifier = Modifier.fillMaxWidth().padding(top = 10.dp).heightIn(min = 52.dp).alpha(if (cancel) 0.4f else 1f)
            if (heard.isEmpty()) Text(ghost, modifier, style = style, color = c.ink3, maxLines = 5, overflow = TextOverflow.Ellipsis)
            // \u5b57\u592a\u591a\u65f6\u53bb\u6389\u524d\u9762\u8bf4\u5b8c\u7684\u6574\u53e5,\u6700\u65b0\u7684\u5b57\u4e00\u76f4\u770b\u5f97\u89c1(\u548c\u8f93\u5165\u6846\u540c\u4e00\u5957)
            else com.orbit.assistant.voice.ui.HeardText(listening?.stable.orEmpty(), listening?.tail.orEmpty(), style, maxLines = 5, modifier)
        }
        if (!converting) {
            Box(Modifier.fillMaxWidth().padding(top = 8.dp), contentAlignment = Alignment.Center) {
                VoiceWave(listening?.level ?: 0f, flat = cancel, reduceMotion = OrbitTheme.reduceMotion, color = if (cancel || edit) c.ink3 else c.accent)
            }
        }
        // \u5728\u8f6c\u65f6\u4e2d\u95f4\u5df2\u7ecf\u5199\u7740\u300c\u8f6c\u6587\u5b57…\u300d,\u5e95\u4e0b\u4e0d\u518d\u91cd\u590d
        if (converting) return@Column
        val foot = when {
            !talk.byTouch -> stringResource(R.string.capsule_voice_foot_a11y)
            cancel -> stringResource(R.string.capsule_voice_foot_cancel)
            edit -> stringResource(R.string.capsule_voice_foot_edit)
            listening?.live == true -> stringResource(if (below) R.string.capsule_voice_foot_send_down else R.string.capsule_voice_foot_send_up)
            else -> stringResource(if (below) R.string.capsule_voice_foot_convert_down else R.string.capsule_voice_foot_convert_up)
        }
        Text(foot, Modifier.fillMaxWidth().padding(top = 8.dp), style = FootText, color = c.ink3, maxLines = 2)
    }
}
