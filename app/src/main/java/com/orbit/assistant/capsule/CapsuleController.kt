package com.orbit.assistant.capsule

import android.animation.ValueAnimator
import android.content.ComponentCallbacks
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.util.TypedValue
import android.view.Gravity
import android.view.ViewConfiguration
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import android.graphics.Rect
import com.orbit.assistant.record.RunStore
import com.orbit.assistant.cap.web.KeptPage
import com.orbit.assistant.core.cap.web.KeptPageClose
import com.orbit.assistant.chat.ConversationStore
import kotlinx.coroutines.withContext
import com.orbit.assistant.OrbitApp
import com.orbit.assistant.cap.phone.a11y.OverlayDrag
import com.orbit.assistant.cap.phone.a11y.OverlayHold
import com.orbit.assistant.cap.phone.a11y.OverlayPlacement
import com.orbit.assistant.cap.phone.a11y.OverlayWindow
import com.orbit.assistant.cap.phone.a11y.ScreenAccessibility
import com.orbit.assistant.core.agent.TaskState
import com.orbit.assistant.core.assembly.knownTools
import com.orbit.assistant.core.run.record.RunEvent
import com.orbit.assistant.settings.FeatureFlags
import com.orbit.assistant.task.DeviceStateWatcher
import com.orbit.assistant.task.TaskCenterState
import com.orbit.assistant.task.TaskRun
import com.orbit.assistant.task.TaskService
import com.orbit.assistant.task.TaskService.Companion.isActive
import com.orbit.assistant.takeover.TakeoverQueue
import com.orbit.assistant.chat.ui.FollowUpMode
import com.orbit.assistant.chat.ui.ChatViewModel
import com.orbit.assistant.chat.ui.Exchange
import com.orbit.assistant.chat.ui.ExchangeStatus
import com.orbit.assistant.ui.ToolLabels
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

/**
 * \u60ac\u6d6e\u80f6\u56ca\u7684\u63a5\u7ebf:\u628a\u5404\u4efb\u52a1\u7684\u72b6\u6001([TaskCenterState.runs] \u548c\u6bcf\u4e2a [TaskRun] \u7684\u72b6\u6001\u3001\u63a5\u7ba1\u9636\u6bb5\u3001\u6d3b\u52a8)\u3001\u5f00\u5173\u3001
 * Orbit \u754c\u9762\u5728\u4e0d\u5728\u524d\u53f0([AppForeground])\u3001\u5c4f\u5e55\u4eae\u6ca1\u4eae([DeviceStateWatcher])\u3001\u65e0\u969c\u788d\u670d\u52a1\u5728\u4e0d\u5728\u4ea4\u7ed9 [CapsuleModel],
 * \u6309\u5b83\u7684\u7ed3\u679c\u7ecf [com.orbit.assistant.cap.phone.a11y.OverlayHost] \u52a0\u4e0a\u3001\u632a\u52a8\u6216\u62c6\u6389\u6d6e\u5c42\u7a97\u53e3\u3002
 * \u70b9\u4e00\u9897\u6216\u80f6\u56ca\u5c55\u5f00\u5361\u7247([CapsuleCards] \u5b9a\u5185\u5bb9,\u53ea\u8bf4\u4e00\u4ef6\u4e8b),\u70b9\u5361\u7247\u5916\u9762\u3001\u6536\u8d77\u6309\u94ae\u6216\u8fd4\u56de\u6536\u56de\u6210\u4e00\u9897(\u770b\u8fc7\u7684\u4e0d\u518d\u5c55\u5f00,\u6a21\u578b\u8bb0\u7740);\u5361\u7247\u548c\u80f6\u56ca\u4e0a\u7684\u6309\u94ae\u90fd\u8f6c\u6210\u4efb\u52a1\u670d\u52a1\u73b0\u6709\u7684\u52a8\u4f5c\u3002
 * \u4e00\u9897\u548c\u5361\u7247\u5404\u5728\u4e00\u4e2a\u7a97\u53e3\u91cc\u3001\u5404\u5f85\u5404\u7684\u4f4d\u7f6e(\u89c1 [window]):\u5c55\u5f00\u65f6\u4e00\u9897\u90a3\u4e2a\u7a97\u53e3\u663e\u5f0f\u9690\u85cf,\u5361\u7247\u5728\u81ea\u5df1\u7684\u7a97\u53e3\u91cc\u4ece\u90a3\u4e00\u9897\u7684\u65b9\u4f4d\u7f29\u653e\u3001\u6de1\u5165,
 * \u6536\u8d77\u65f6\u7f29\u56de\u53bb,\u4e00\u9897\u518d\u5728\u8fb9\u4e0a\u5192\u51fa\u6765([OverlayMotion]:\u53ea\u52a8\u56fe\u5c42,\u4e0d\u632a\u7a97\u53e3,\u4e5f\u4e0d\u9010\u5e27\u6539\u7a97\u53e3\u5927\u5c0f)\u3002
 * \u53cc\u51fb\u4e00\u9897\u6216\u80f6\u56ca(\u89c1 [DoubleTap]:\u5355\u51fb\u8981\u7b49\u53cc\u51fb\u7684\u65f6\u9650\u8fc7\u53bb\u624d\u5c55\u5f00,\u4e24\u4e0b\u8fd8\u8981\u540c\u6765\u6e90\u3001\u843d\u70b9\u76f8\u8fd1)\u628a\u7528\u6237\u6b64\u523b\u7684\u5c4f\u5e55\u622a\u8fdb\u90a3\u5f20\u5361\u7247\u7684\u8f93\u5165\u6846\u9884\u89c8,
 * \u4e0d\u76f4\u63a5\u53d1\u51fa;\u7528\u6237\u770b\u8fc7\u9884\u89c8\u3001\u6309\u53d1\u9001\u540e\u624d\u548c\u5728\u5361\u7247\u91cc\u53d1\u4e00\u53e5\u8bdd\u8d70\u540c\u4e00\u6761\u8def\u3002\u5361\u7247\u8f93\u5165\u6846\u5de6\u8fb9\u7684\u622a\u5c4f\u6309\u94ae\u4e5f\u6302\u5728\u8f93\u5165\u6846\u4e0a\u9762,\u53ef\u4ee5\u8865\u4e00\u53e5\u518d\u53d1\u3002
 * \u622a\u7684\u65f6\u5019\u6d6e\u5c42\u5148\u85cf\u8d77\u6765,\u622a\u5b8c\u518d\u51fa\u6765,\u4e00\u9897\u4e0a\u95ea\u4e00\u4e0b\u3002
 * \u5361\u7247\u5e95\u90e8\u7684\u8f93\u5165\u6846\u70b9\u5f00\u65f6\u6d6e\u5c42\u624d\u80fd\u63a5\u6536\u952e\u76d8,\u53d1\u51fa\u3001\u6536\u8d77\u3001\u70b9\u5916\u9762\u3001\u6309\u8fd4\u56de\u65f6\u9a6c\u4e0a\u8fd8\u56de\u53bb;\u8f93\u5165\u6cd5\u5f39\u51fa\u65f6\u80f6\u56ca\u548c\u5361\u7247\u632a\u5230\u5b83\u4e0a\u9762\u3002
 * \u957f\u6309\u4e00\u9897\u6216\u80f6\u56ca\u8bf4\u8bdd(\u89c1 [CapsuleTalk]\u3001[CapsuleVoicePanel]):\u6309\u7740\u65f6\u6574\u5c4f\u538b\u6697\u3001\u80f6\u56ca\u65c1\u8fb9\u6d6e\u51fa\u9762\u677f\u548c\u300c\u53d6\u6d88\u300d\u300c\u6539\u4e00\u6539\u300d\u4e24\u4e2a\u843d\u70b9,
 * \u677e\u5f00\u76f4\u63a5\u53d1\u7ed9\u5355\u51fb\u4f1a\u5c55\u5f00\u7684\u90a3\u5f20\u5361\u7247(\u548c\u53cc\u51fb\u53d1\u5c4f\u5e55\u540c\u4e00\u5957\u627e\u76ee\u6807),\u62d6\u5230\u300c\u6539\u4e00\u6539\u300d\u6253\u5f00\u5361\u7247\u3001\u5b57\u5728\u8f93\u5165\u6846\u91cc,\u62d6\u5230\u300c\u53d6\u6d88\u300d\u4e22\u6389;
 * \u53d1\u51fa\u3001\u6ca1\u542c\u6e05\u3001\u7528\u4e0d\u4e86\u65f6\u80f6\u56ca\u4e0a\u95ea\u4e00\u53e5([note])\u3002\u9762\u677f\u5728\u4e00\u9897\u90a3\u4e2a\u7a97\u53e3\u4e0b\u9762\u7684\u53e6\u4e00\u4e2a\u7a97\u53e3\u91cc,\u4e0d\u63a5\u89e6\u6478\u3002
 * \u5361\u7247\u5c55\u5f00\u65f6\u624d\u6536\u90a3\u4ef6\u4e8b\u7684\u753b\u9762(\u6bcf\u79d2\u81f3\u591a [PREVIEW_FPS] \u5f20,\u6ca1\u53d8\u4e0d\u63a8)\u3002\u5e73\u65f6\u662f\u4e00\u9897\u56fe\u6807,\u6709\u4e8b\u8981\u8bf4\u65f6\u5c55\u5f00\u6210\u80f6\u56ca(\u6a21\u578b\u5b9a);
 * \u53ef\u4ee5\u62d6,\u677e\u624b\u8d34\u5230\u6700\u8fd1\u7684\u5de6\u8fb9\u6216\u53f3\u8fb9;\u505c\u7684\u4f4d\u7f6e\u6309\u8fb9\u548c\u9ad8\u5ea6\u6bd4\u4f8b\u8bb0\u5728 [FeatureFlags],\u8f6c\u5c4f\u540e\u6309\u6bd4\u4f8b\u91cd\u65b0\u6446\u3002
 * \u5361\u7247\u5de6\u53f3\u5c45\u4e2d(\u5bf9\u8bdd\u5361\u7247\u56fa\u5b9a\u9ad8,\u4efb\u52a1\u5361\u7247\u6309\u5185\u5bb9\u9ad8\u3001\u6700\u591a\u4e00\u6837\u9ad8),\u6309\u7740\u6807\u9898\u680f\u4e0a\u4e0b\u62d6,\u4e0a\u8fb9\u7684\u6bd4\u4f8b\u53e6\u8bb0\u4e00\u4efd,\u6362\u5361\u7247\u65f6\u4e0a\u8fb9\u4e0d\u52a8;
 * \u5bf9\u8bdd\u5361\u7247\u7684\u6765\u56de\u4ece [ConversationStore] \u8bfb(\u548c\u5bf9\u8bdd\u9875\u540c\u4e00\u4efd),
 * \u64cd\u4f5c\u8fc7\u7684 App \u4ece\u90a3\u4e00\u8f6e\u7684\u8fd0\u884c\u8bb0\u5f55([RunStore])\u91cc\u8bfb\u3002
 * \u6d6e\u5c42\u753b\u4e0d\u51fa\u6765(\u670d\u52a1\u521a\u65ad\u5f00\u3001\u7cfb\u7edf\u4e0d\u8ba9)\u65f6\u8fd9\u4e2a\u670d\u52a1\u5b9e\u4f8b\u4e0a\u4e0d\u518d\u91cd\u8bd5,\u80f6\u56ca\u4e0d\u51fa\u73b0,\u901a\u77e5\u7167\u65e7\u3002\u5168\u90e8\u5728\u4e3b\u7ebf\u7a0b\u3002
 */
class CapsuleController(
    internal val context: Context,
    internal val tasks: TaskCenterState,
    internal val foreground: AppForeground,
    /** \u51e0\u4e2a\u4efb\u52a1\u5171\u7528\u7684\u63a5\u7ba1\u961f\u5217:\u5361\u7247\u548c\u90a3\u4e00\u6761\u4e0a\u7684\u5148\u540e\u4ece\u8fd9\u91cc\u8bfb\u3002 */
    internal val takeoverQueue: TakeoverQueue,
) {
    internal val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    internal val model = CapsuleModel(::reasonLabel)
    internal val flags = FeatureFlags.get(context)
    /** \u4efb\u52a1\u7ed3\u675f\u540e\u7559\u5728\u540e\u53f0\u8fd0\u884c\u7684\u90a3\u4e00\u9875(\u6ca1\u6709\u4efb\u52a1\u65f6\u80f6\u56ca\u8bf4\u5b83,\u5361\u7247\u91cc\u80fd\u770b\u753b\u9762\u3001\u5173\u6389)\u3002 */
    internal val keeper get() = (context.applicationContext as OrbitApp).pageKeeper
    internal val toolLabels by lazy { ToolLabels(knownTools()) }
    internal val appLabels = HashMap<String, String>()
    /** \u5404\u4efb\u52a1\u8fd9\u4e00\u95ee\u4e00\u7b54\u6b64\u523b\u7684\u6837\u5b50,\u548c\u5bf9\u8bdd\u9875\u540c\u4e00\u5957\u63a8\u6cd5(\u6b65\u9aa4\u3001\u8981\u4f60\u505a\u7684\u4e8b\u3001\u7ed3\u679c)\u3002 */
    internal val exchanges = HashMap<String, Exchange>()

    internal var view by mutableStateOf<CapsuleView.Shown?>(null)
    internal var card by mutableStateOf<CardView?>(null)
    /** \u540c\u8fdb\u7a0b\u7684\u6392\u961f\u961f\u5217;\u5361\u7247\u6309\u81ea\u5df1\u7684\u5bf9\u8bdd\u6570\u660e\u786e\u6392\u961f\u7684\u9879\u3002 */
    internal var followUps by mutableStateOf<List<com.orbit.assistant.task.QueuedFollowUp>>(emptyList())
    internal var preview by mutableStateOf<Bitmap?>(null)
    internal var zoomed by mutableStateOf(false)
    internal var dock by mutableStateOf(flags.capsuleDock())
    internal var edgeHidden by mutableStateOf(false)
    internal var inputUi by mutableStateOf(CardInputUi())
    /** \u622a\u5230\u4e00\u5c4f\u65f6\u52a0\u4e00:\u4e00\u9897\u4e0a\u95ea\u4e00\u4e0b\u3002 */
    internal var flash by mutableIntStateOf(0)
    internal val taps = DoubleTap(
        ViewConfiguration.getDoubleTapTimeout().toLong(),
        ViewConfiguration.get(context).scaledTouchSlop.toFloat(),
    )
    internal data class Touch(val at: Long, val x: Float, val y: Float, val source: Int)
    /** \u6700\u8fd1\u4e00\u6b21\u80f6\u56ca\u7a97\u53e3\u7684 ACTION_DOWN;Compose \u7684 onClick \u4e0d\u5e26\u89e6\u6478\u4fe1\u606f,\u5728\u8fd9\u91cc\u8865\u4e0a\u3002 */
    internal var capsuleTouch: Touch? = null
    internal var tapJob: Job? = null

    /** \u4efb\u4f55\u4e0d\u662f\u666e\u901a\u7b2c\u4e8c\u4e0b\u7684\u4ea4\u4e92\u90fd\u4ece\u8fd9\u91cc\u6253\u65ad\u5f85\u5b9a\u70b9\u51fb,\u907f\u514d\u8de8\u64cd\u4f5c\u62fc\u51fa\u53cc\u51fb\u3002 */
    internal fun resetTaps() {
        tapJob?.cancel()
        taps.reset()
        capsuleTouch = null
    }

    /** \u6b63\u5728\u622a\u5c4f(\u6d6e\u5c42\u85cf\u7740):\u8fd9\u65f6\u7684\u70b9\u6309\u3001\u518d\u622a\u90fd\u4e0d\u7b97\u3002 */
    internal var capturing = false
    /** \u5728\u5361\u7247\u91cc\u53d1\u4e86\u8bdd\u7684\u90a3\u4e2a\u5bf9\u8bdd:\u5c55\u5f00\u65f6\u8ddf\u7740\u5b83\u7684\u4efb\u52a1,\u597d\u770b\u5230\u56de\u7b54\u3002 */
    internal var follow: String? = null
    /** \u7a7a\u95f2\u5361\u7247\u63a5\u7740\u7684\u6700\u8fd1\u90a3\u6bb5\u5bf9\u8bdd(\u70b9\u5f00\u7a7a\u95f2\u56fe\u6807\u65f6\u8bfb\u4e00\u6b21)\u3002 */
    internal var idle: CardView.Chat? = null
    /** \u5361\u7247\u6807\u9898\u680f\u7684\u7535\u6e90\u6309\u94ae\u70b9\u8fc7:\u5361\u7247\u91cc\u6362\u6210\u300c\u5b8c\u5168\u9000\u51fa\u300d\u7684\u786e\u8ba4,\u4e0d\u9a6c\u4e0a\u9000\u3002 */
    internal var quitConfirm by mutableStateOf(false)

    /** \u957f\u6309\u8bf4\u8bdd;[talkIdle] \u662f\u7a7a\u95f2\u56fe\u6807\u4e0a\u5f00\u59cb\u8bf4\u65f6\u53bb\u8bfb\u7684\u6700\u8fd1\u90a3\u6bb5\u5bf9\u8bdd(\u8bf4\u5b8c\u53d1\u7ed9\u5b83)\u3002 */
    internal val talk = CapsuleTalk(context, { (context.applicationContext as OrbitApp).voice }, scope, ::spoken)
    internal var talkIdle: Deferred<CardView.Chat>? = null
    /** \u80f6\u56ca\u4e0a\u4e34\u65f6\u95ea\u7684\u4e00\u53e5(\u5df2\u53d1\u51fa\u3001\u6ca1\u542c\u6e05\u3001\u7528\u4e0d\u4e86);\u5230\u65f6\u81ea\u5df1\u6d88\u5931\u3002 */
    internal var note by mutableStateOf<CapsuleNote?>(null)
    internal var noteJob: Job? = null
    internal var noteCount = 0

    /**
     * \u5bf9\u8bdd\u5361\u7247\u7684\u6765\u56de:[threadOf] \u90a3\u4e2a\u5bf9\u8bdd\u8bb0\u4e0b\u7684\u5168\u90e8\u8f6e\u6b21([past],\u540e\u53f0\u4ece [ConversationStore] \u8bfb,\u548c\u5bf9\u8bdd\u9875\u540c\u4e00\u4efd;\u8fd8\u6ca1\u8bfb\u5230\u4e3a null),
     * \u6392\u6700\u540e [shownTurns] \u8f6e,\u63a5\u4e0a\u8fd8\u6ca1\u8bb0\u8fdb\u53bb\u7684\u4efb\u52a1;[thread] \u662f\u6b64\u523b\u7ed9\u754c\u9762\u7684\u3002[threadMark] \u662f\u4e0a\u6b21\u8bfb\u65f6\u8fd9\u4e2a\u5bf9\u8bdd\u91cc\u6709\u54ea\u4e9b\u4efb\u52a1\u3001\u7ed3\u675f\u6ca1\u6709,
     * \u53d8\u4e86(\u4efb\u52a1\u7ed3\u675f\u3001\u62ff\u6389,\u90a3\u4e00\u8f6e\u8fd9\u65f6\u624d\u8bb0\u8fdb\u5bf9\u8bdd)\u5c31\u91cd\u8bfb\u3002[placesOf] \u6309\u8fd0\u884c\u8bb0\u5f55\u7f16\u53f7\u8bb0\u7740\u90a3\u4e00\u8f6e\u64cd\u4f5c\u8fc7\u7684 App \u548c\u7f51\u7ad9\u3002
     */
    internal var thread by mutableStateOf<ChatThread?>(null)
    internal var threadOf: String? = null
    internal var past: List<PastTurn>? = null
    /** \u8fd9\u4e2a\u5bf9\u8bdd\u8d77\u597d\u7684\u6807\u9898(\u6ca1\u6709\u65f6\u5361\u7247\u7528\u7b2c\u4e00\u53e5\u8bdd)\u3002 */
    internal var pastTitle: String? = null
    internal var shownTurns = CapsuleThreads.PAGE
    internal var threadMark: Any? = null
    internal var threadJob: Job? = null
    internal val placesOf = HashMap<String, List<String>>()
    internal val runStore by lazy { RunStore(context) }

    /** \u5361\u7247\u770b\u5f97\u89c1\u7684\u6700\u9ad8\u9ad8\u5ea6(\u50cf\u7d20,\u6309\u5c4f\u5e55\u548c\u8f93\u5165\u6cd5\u5b9a);0 \u662f\u8fd8\u6ca1\u6446\u8fc7\u3002[cardFraction] \u662f\u5361\u7247\u4e0a\u8fb9\u7684\u6bd4\u4f8b,\u8bb0\u5728 [FeatureFlags]\u3002 */
    internal var cardHeight by mutableIntStateOf(0)
    internal var cardFraction = flags.capsuleCardFraction()
    /** \u5361\u7247\u6807\u9898\u680f\u5728\u7a97\u53e3\u91cc\u7684\u4f4d\u7f6e:\u53ea\u6709\u6309\u7740\u5b83\u80fd\u62d6\u5361\u7247\u3002 */
    internal var cardHandle: Rect? = null
    /** \u7528\u6237\u5c4f\u5e55\u4e0a\u8f93\u5165\u6cd5\u7684\u4e0a\u8fb9;\u6ca1\u5f39\u51fa\u4e3a null\u3002\u80f6\u56ca\u548c\u5361\u7247\u90fd\u8ba9\u5f00\u5b83\u3002 */
    internal var imeTop: Int? = null
    /**
     * \u8fd9\u4e00\u8f6e\u8f93\u5165\u6cd5\u5f39\u51fa\u671f\u95f4\u6446\u5361\u7247\u7528\u7684\u4e0a\u8fb9:\u952e\u76d8\u53d8\u9ad8\u65f6\u9a6c\u4e0a\u8ddf,\u53d8\u77ee\u65f6\u5ffd\u7565\u5019\u9009\u884c\u3001\u5de5\u5177\u680f\u90a3\u79cd\u4e00\u884c\u7684\u9ad8\u5ea6
     * (\u89c1 [CapsuleDocking.tallestImeTop])\u3002\u4e2d\u6587\u8f93\u5165\u6cd5\u6253\u62fc\u97f3\u65f6\u8f93\u5165\u6cd5\u591a\u4e00\u884c\u5c11\u4e00\u884c,\u5361\u7247\u4e0d\u8ddf\u7740\u53cd\u590d\u53d8\u9ad8\u77ee\u3001\u4e0a\u4e0b\u632a\u3002
     * \u8f93\u5165\u6cd5\u6536\u8d77\u65f6\u6e05\u6389,\u4e0b\u6b21\u5f39\u51fa\u91cd\u65b0\u8bb0\u3002
     */
    internal var cardImeTop: Int? = null
    internal var imeJob: Job? = null

    /** \u80f6\u56ca\u6b64\u523b\u7684\u900f\u660e\u5ea6(\u4e0d\u78b0\u5b83\u51e0\u79d2\u540e\u6de1\u4e0b\u53bb);[lastActive] \u662f\u4e0a\u6b21\u78b0\u5230\u6216\u72b6\u6001\u53d8\u4e86\u7684\u65f6\u523b\u3002 */
    internal var alpha by mutableStateOf(1f)
    internal var lastActive = 0L
    internal var look: CapsuleLook? = null
    internal var lastLook: CapsuleLook? = null
    internal var fadeJob: Job? = null

    /** \u5361\u7247\u5c55\u5f00\u7740;[closing] \u662f\u6b63\u5728\u7f29\u56de\u80f6\u56ca\u90a3\u8fb9(\u52a8\u6548\u505a\u5b8c\u624d\u771f\u7684\u6536\u8d77)\u3002 */
    internal var expanded = false
    internal var closing by mutableStateOf(false)
    /** \u5361\u7247\u771f\u7684\u5f00\u59cb\u51fa\u6765\u4e86:\u8fd9\u65f6\u4e00\u9897\u624d\u8ba9\u5f00(\u5361\u7247\u6392\u7248\u3001\u51fa\u6765\u524d\u4e00\u9897\u8fd8\u5728\u539f\u5904,\u4e0d\u7a7a\u7740);\u5361\u7247\u5f00\u59cb\u5f80\u56de\u7f29\u65f6\u4e00\u9897\u5c31\u56de\u6765\u3002 */
    internal var cardOut by mutableStateOf(false)
    /** \u5c55\u5f00\u524d\u90a3\u4e00\u9897\u7684\u4e2d\u5fc3(\u5c4f\u5e55\u7eb5\u5750\u6807)\u548c\u5361\u7247\u7a97\u53e3\u7684\u4e0a\u8fb9:\u5361\u7247\u4ece\u90a3\u4e00\u9897\u7684\u65b9\u4f4d\u957f\u51fa\u6765\u3001\u7f29\u56de\u53bb\u3002 */
    internal var anchorY = 0
    internal var cardTop by mutableIntStateOf(0)
    internal var previewKey: String? = null
    internal var previewJob: Job? = null

    /** \u300c\u4f60\u6765\u5904\u7406\u300d\u90a3\u4e00\u6761\u7684\u9ad8\u5ea6\u6bd4\u4f8b(\u53ea\u5728\u8fd9\u6b21\u8fd0\u884c\u91cc\u8bb0\u7740)\u3002 */
    internal var barFraction = 0f
    internal var dragging = false
    internal var dragStartX = 0
    internal var dragStartY = 0
    internal var placedY = 0
    /** \u5361\u7247\u7a97\u53e3\u7684\u4e0a\u8fb9\u3002 */
    internal var cardY = 0
    internal var snap: ValueAnimator? = null

    /**
     * \u4e24\u4e2a\u6d6e\u5c42\u7a97\u53e3,\u5404\u81ea\u5f85\u5728\u81ea\u5df1\u7684\u4f4d\u7f6e\u4e0a,\u5c55\u5f00\u3001\u6536\u8d77\u65f6\u8c01\u90fd\u4e0d\u632a:[window] \u653e\u4e00\u9897\u3001\u80f6\u56ca\u548c\u90a3\u4e00\u6761,\u505c\u5728\u8fb9\u4e0a;[cardWindow] \u653e\u5361\u7247,
     * \u5de6\u53f3\u5c45\u4e2d(\u6536\u8d77\u65f6\u663e\u5f0f\u8bbe\u4e3a\u4e0d\u53ef\u89c1,\u91cc\u9762\u968f\u540e\u7a7a\u51fa\u6765,\u4e0d\u6321\u4e0b\u9762\u7684 App)\u3002\u4e00\u4e2a\u7a97\u53e3\u5728\u4e00\u9897\u548c\u5361\u7247\u7684\u4f4d\u7f6e\u95f4\u6765\u56de\u632a,\u7cfb\u7edf\u4f1a\u628a\u632a\u52a8\u505a\u6210\u6ed1\u8fc7\u53bb\u7684\u52a8\u753b
     * (\u5b89\u5353\u539f\u7248\u7684\u7a97\u53e3\u79fb\u52a8\u52a8\u753b),\u770b\u4e0a\u53bb\u662f\u4e00\u9897\u4ece\u4e2d\u95f4\u6ed1\u56de\u8fb9\u4e0a\u3001\u5361\u7247\u4ece\u8fb9\u4e0a\u6ed1\u5230\u4e2d\u95f4\u3002
     */
    internal var window: OverlayWindow? = null
    internal var cardWindow: OverlayWindow? = null
    /** \u957f\u6309\u8bf4\u8bdd\u65f6\u7684\u9762\u677f,\u5728\u4e00\u9897\u90a3\u4e2a\u7a97\u53e3\u4e0b\u9762(\u538b\u6697\u4e0d\u76d6\u4f4f\u80f6\u56ca);\u5e73\u65f6\u7a7a\u7740\u6ca1\u6709\u5927\u5c0f\u3002\u52a0\u4e0d\u4e0a\u65f6\u4e0d\u80fd\u957f\u6309\u8bf4\u8bdd\u3002 */
    internal var panelWindow: OverlayWindow? = null
    /** \u7a97\u53e3\u52a0\u5728\u54ea\u4e2a\u670d\u52a1\u5b9e\u4f8b\u4e0a;\u670d\u52a1\u6362\u4e86,\u65e7\u7a97\u53e3\u5df2\u968f\u65e7\u5b9e\u4f8b\u62c6\u6389\u3002 */
    internal var windowOn: ScreenAccessibility? = null
    /** \u5728\u8fd9\u4e2a\u670d\u52a1\u5b9e\u4f8b\u4e0a\u52a0\u7a97\u53e3\u5931\u8d25\u8fc7:\u4e0d\u518d\u8bd5,\u7b49\u670d\u52a1\u91cd\u8fde\u3002 */
    internal var failedOn: ScreenAccessibility? = null
    internal var tick: Job? = null
    internal val ticks = MutableStateFlow(0)
    internal var last: Snapshot? = null

    internal val _showing = MutableStateFlow(false)
    /** \u80f6\u56ca\u6b64\u523b\u771f\u7684\u663e\u793a\u5728\u4eae\u7740\u7684\u5c4f\u5e55\u4e0a;\u4efb\u52a1\u670d\u52a1\u636e\u6b64\u628a\u300c\u9700\u8981\u4f60\u300d\u901a\u77e5\u53d1\u5f97\u5b89\u9759\u4e9b\u3002 */
    val showing: StateFlow<Boolean> = _showing.asStateFlow()

    @OptIn(ExperimentalCoroutinesApi::class)
    fun start() {
        val screen = DeviceStateWatcher(context) { -1 }
        // \u7528\u6237\u70b9\u4e86\u300c\u5b8c\u5168\u9000\u51fa\u300d:\u6309\u5f00\u5173\u5173\u7740\u7b97,\u76f4\u5230\u7528\u6237\u91cd\u65b0\u6253\u5f00 Orbit([resume] \u6e05\u6389\u6807\u8bb0\u540e\u518d\u4eae\u51fa\u6765)
        val mode = combine(flags.capsuleModeChanges(), flags.quitChanges()) { m, quit -> if (quit) CapsuleMode.Off else m }
        val fullscreen = combine(flags.capsuleHideFullscreenChanges(), ScreenAccessibility.instance, mode) { enabled, service, m ->
            service.takeIf { enabled && m != CapsuleMode.Off }
        }.flatMapLatest { service -> service?.overlays()?.fullscreenChanges() ?: flowOf(false) }
        scope.launch {
            combine(
                combine(
                    runs(),
                    combine(
                        mode,
                        flags.capsuleIdleOpacityChanges(),
                        flags.capsuleHideAtEdgeChanges(),
                        flags.capsuleCardScaleChanges(),
                    ) { m, opacity, hideAtEdge, cardScale -> RenderSettings(m, opacity, hideAtEdge, cardScale) },
                    foreground.visible, screen.locked, ScreenAccessibility.instance,
                ) { r, settings, f, l, a ->
                    Snapshot(r, settings.mode, f, l, a,
                        opacity = settings.opacity, hideAtEdge = settings.hideAtEdge, cardScale = settings.cardScale)
                }.combine(fullscreen) { s, full -> s.copy(fullscreen = full) },
                ticks,
                keeper.page,
                // \u4e3b\u52a8\u80fd\u529b\u5224\u4e3a\u503c\u5f97\u63d0\u9192\u3001\u8fd8\u6ca1\u770b\u7684\u6761\u6570(\u53ea\u8981\u4e2a\u6570)
                com.orbit.assistant.proactive.NoticeHintList.unseenCount(context),
            ) { s, _, kept, notices -> s.copy(kept = kept, notices = notices) }.collect(::render)
        }
        // \u8bf4\u8bdd\u9762\u677f\u51fa\u6765\u65f6\u94fa\u6ee1\u6574\u5c4f(\u538b\u6697\u80cc\u540e),\u6536\u8d77\u65f6\u663e\u5f0f\u6536\u6389(\u89c1 [syncPanelWindow])
        scope.launch { snapshotFlow { talk.active }.collect { syncPanelWindow() } }
        // \u6392\u961f\u6761:\u5361\u7247\u6309\u81ea\u5df1\u7684\u5bf9\u8bdd\u663e\u793a\u8fd8\u6709\u51e0\u4ef6
        scope.launch { (context.applicationContext as OrbitApp).followUpQueue.changes.collect { followUps = it } }
        // \u505c\u6b62\u540e\u7684\u4ea4\u4ee3\u5199\u597d(\u6216\u5199\u4e0d\u6210)\u65f6\u90a3\u4e00\u8f6e\u5df2\u6539\u8fdb\u5bf9\u8bdd:\u91cd\u8bfb\u8bb0\u4e0b\u7684\u8f6e\u6b21
        scope.launch { tasks.summarizing.collect { threadOf?.let(::loadPast) } }
        // \u5bf9\u8bdd\u5220\u6389\u4e86:\u89c1 [forget]
        scope.launch { ConversationStore.shared(context).deletions.collect(::forget) }
        // \u5361\u7247\u4e0a\u8fd9\u4e2a\u5bf9\u8bdd\u7684\u6807\u9898\u53d8\u4e86(\u7528\u6237\u5728\u4fa7\u680f\u6539\u4e86\u540d\u3001\u540e\u53f0\u8d77\u597d\u4e86\u6807\u9898):\u5361\u7247\u9876\u4e0a\u300c\u63a5\u7740\u300c…\u300d\u804a\u300d\u8ddf\u7740\u6362
        scope.launch {
            val store = ConversationStore.shared(context)
            store.changes.collect { id ->
                if (id != threadOf) return@collect
                val title = withContext(Dispatchers.IO) { store.title(id) }
                if (id == threadOf && title != pastTitle) {
                    pastTitle = title
                    rebuildThread()
                }
            }
        }
        // \u8f6c\u5c4f:\u6309\u8bb0\u4e0b\u7684\u8fb9\u548c\u6bd4\u4f8b\u91cd\u65b0\u6446;\u7cfb\u7edf\u7ed9\u65b0\u5c3a\u5bf8\u53ef\u80fd\u7a0d\u665a\u4e00\u70b9,\u8fc7\u4e00\u4f1a\u513f\u518d\u6446\u4e00\u6b21
        context.registerComponentCallbacks(object : ComponentCallbacks {
            override fun onConfigurationChanged(newConfig: Configuration) {
                resetTaps()
                // \u5c4f\u5e55\u5c3a\u5bf8\u6362\u4e86,\u4e0a\u4e00\u8f6e\u8bb0\u7684\u8f93\u5165\u6cd5\u4f4d\u7f6e\u4e0d\u518d\u4f5c\u6570;\u7b49\u8f93\u5165\u6cd5\u7a97\u53e3\u7684\u4e0b\u4e00\u6b21\u53d8\u5316\u91cd\u65b0\u8bb0
                cardImeTop = null
                place()
                scope.launch {
                    delay(ROTATE_SETTLE_MS)
                    place()
                }
            }

            @Deprecated("Deprecated in Java")
            override fun onLowMemory() = Unit
        })
    }

    /** \u7528\u6237\u70b9\u4e86\u300c\u5b8c\u5168\u9000\u51fa\u300d:\u9a6c\u4e0a\u62c6\u6389\u6d6e\u5c42\u3002\u8fdb\u7a0b\u53ef\u80fd\u88ab\u65e0\u969c\u788d\u670d\u52a1\u91cd\u65b0\u62c9\u8d77,\u5c4a\u65f6\u6309\u9000\u51fa\u6807\u8bb0\u4e0d\u518d\u753b(\u89c1 [start])\u3002 */
    fun stopNow() {
        quitConfirm = false
        hide(clearLastLook = true)
    }

    /** \u7528\u6237\u53c8\u6253\u5f00\u4e86 Orbit:\u9000\u51fa\u6807\u8bb0\u5df2\u6e05\u6389,\u6309\u6b64\u523b\u7684\u72b6\u6001\u91cd\u65b0\u753b(\u8fdb\u7a0b\u6ca1\u88ab\u6740\u3001\u53c8\u56de\u5230\u524d\u53f0\u65f6\u7528\u5f97\u4e0a)\u3002 */
    fun resume() {
        quitConfirm = false
        refresh()
    }

    internal data class RenderSettings(
        val mode: CapsuleMode,
        val opacity: CapsuleIdleOpacity,
        val hideAtEdge: Boolean,
        val cardScale: CapsuleCardScale,
    )

    internal data class Snapshot(
        val runs: List<CapsuleRun>, val mode: CapsuleMode, val orbitInForeground: Boolean, val locked: Boolean,
        val service: ScreenAccessibility?,
        /** \u4efb\u52a1\u7ed3\u675f\u540e\u7559\u5728\u540e\u53f0\u8fd0\u884c\u7684\u90a3\u4e00\u9875\u3002 */
        val kept: KeptPage? = null,
        val opacity: CapsuleIdleOpacity = CapsuleIdleOpacity.DEFAULT,
        val notices: Int = 0,
        /** \u5c55\u5f00\u5361\u7247\u7684\u7f29\u653e\u6863\u4f4d,\u6539\u4e86\u5f53\u573a\u751f\u6548(\u89c1 [CardOverlay])\u3002 */
        val cardScale: CapsuleCardScale = CapsuleCardScale.DEFAULT,
        val hideAtEdge: Boolean = false,
        val fullscreen: Boolean = false,
    )

    /**
     * \u5404\u4efb\u52a1\u6b64\u523b\u7684\u6837\u5b50\u3002\u4efb\u52a1\u6536\u5c3e\u540e\u4f1a\u4ece [TaskCenterState.runs] \u91cc\u62ff\u6389;\u62ff\u6389\u65f6\u5b83\u7684\u72b6\u6001\u5df2\u662f\u7ec8\u6001,
     * \u8fd8\u5e26\u7740\u5b83(\u5230\u4efb\u52a1\u5217\u8868\u518d\u53d8\u4e3a\u6b62),\u6a21\u578b\u624d\u80fd\u8bb0\u4e0b\u300c\u529e\u597d\u4e86\u300d\u5e76\u505c\u4e00\u4f1a\u513f,\u505c\u5b8c\u4ee5\u540e\u518d\u5217\u7740\u5b83\u6a21\u578b\u4e5f\u4e0d\u7b97\u3002
     * \u6ca1\u5230\u7ec8\u6001\u5c31\u88ab\u62ff\u6389\u7684(\u670d\u52a1\u88ab\u9500\u6bc1)\u76f4\u63a5\u4e0d\u7b97\u3002
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    internal fun runs(): Flow<List<CapsuleRun>> {
        var previous = emptyList<TaskRun>()
        return tasks.runs.flatMapLatest { current ->
            val gone = previous.filter { r -> current.none { it === r } && !r.state.value.isActive() }
            previous = current
            val all = current + gone
            exchanges.keys.retainAll(all.map { it.key }.toSet())
            if (all.isEmpty()) flowOf(emptyList())
            else combine(all.map { r ->
                // \u6b64\u523b\u5728\u64cd\u4f5c\u753b\u9762:\u6709\u81ea\u5df1\u7684\u865a\u62df\u5c4f,\u6216\u6b63\u5728\u7528\u5185\u7f6e\u6d4f\u89c8\u5668(\u5361\u7247\u636e\u6b64\u9009\u4efb\u52a1\u5361\u7247\u8fd8\u662f\u5bf9\u8bdd\u5361\u7247)
                combine(r.state, r.takeoverStage, r.activities, r.displayId, r.webOpen) { s, st, acts, display, web ->
                    CapsuleRun(
                        r.key, r.conversationId, s, st, r.goal, exchange(r, s, acts),
                        runId = r.runId.value, onScreen = display >= 0 || web,
                    )
                }.combine(r.steers) { c, steers -> c.copy(steers = steers) }
            }) { it.toList() }.combine(takeoverQueue.changes) { list, _ ->
                // \u63a5\u7ba1\u961f\u91cc\u7684\u5148\u540e:\u6392\u961f\u53d8\u4e86(\u524d\u9762\u90a3\u4ef6\u4ea4\u8fd8\u4e86)\u5c31\u91cd\u8bfb,\u4e0b\u4e00\u4ef6\u9a6c\u4e0a\u6210\u4e3a\u300c\u9700\u8981\u4f60\u300d
                list.map { c ->
                    val owner = all.firstOrNull { it.key == c.key }?.takeover ?: return@map c
                    val ahead = takeoverQueue.ahead(owner)
                    if (ahead < 0) c else c.copy(queueAhead = ahead, queueBehind = takeoverQueue.behind(owner))
                }
            }
        }
    }

    internal fun exchange(r: TaskRun, s: TaskState, acts: List<RunEvent.Activity>): Exchange {
        val before = exchanges[r.key] ?: Exchange(r.goal, emptyList(), ExchangeStatus.Working, live = true)
        return ChatViewModel.reduce(before.copy(activities = acts), s, ::appLabel, toolLabels::label).also { exchanges[r.key] = it }
    }

    /** \u793a\u8303\u5f00\u59cb\u540e\u6536\u8d77\u5361\u7247\uff0c\u514d\u5f97\u76d6\u4f4f\u7528\u6237\u8981\u6307\u7684\u5730\u65b9\u3002 */
    fun yieldToTeaching() {
        if (expanded) collapse()
    }

    /** \u6309\u7740\u6807\u9898\u680f\u4e0a\u4e0b\u62d6\u5361\u7247(\u5de6\u53f3\u5c45\u4e2d\u4e0d\u52a8);\u677e\u624b\u8bb0\u4e0b\u4e0a\u8fb9\u7684\u6bd4\u4f8b,\u4e0b\u6b21\u5c55\u5f00\u3001\u6362\u5361\u7247\u548c\u8f6c\u5c4f\u540e\u6309\u5b83\u6446\u3002 */
    internal val cardDrag = object : OverlayDrag {
        override fun start() {
            dragging = true
            dragStartY = cardY
        }

        override fun move(dx: Float, dy: Float) {
            val w = cardWindow ?: return
            val a = cardArea() ?: return
            if (!dragging) return
            val base = area(ime = false) ?: a
            w.place(OverlayPlacement(Gravity.TOP or Gravity.CENTER_HORIZONTAL, 0, CardDocking.dragY(dragStartY, dy, base, a, cardFull(base), w.height)))
        }

        override fun end(dx: Float, dy: Float) {
            val w = cardWindow
            val a = cardArea()
            val was = dragging
            dragging = false
            if (!was || w == null || a == null) return
            val base = area(ime = false) ?: a
            val full = cardFull(base)
            cardFraction = CardDocking.release(CardDocking.dragY(dragStartY, dy, base, a, full, w.height), base, full)
            flags.setCapsuleCardFraction(cardFraction)
            place()
        }
    }

    /** \u62d6\u80f6\u56ca(\u5de6\u53f3\u4e0a\u4e0b)\u6216\u300c\u4f60\u6765\u5904\u7406\u300d\u90a3\u4e00\u6761(\u53ea\u4e0a\u4e0b);\u5361\u7247\u89c1 [cardDrag]\u3002 */
    internal val drag = object : OverlayDrag {
        override fun start() {
            val w = window ?: return
            val a = area() ?: return
            resetTaps()
            snap?.cancel()
            val wasHidden = edgeHidden
            wake()
            dragging = true
            // The revealed ball is 40dp plus its shadow room; its layout resize arrives next frame.
            dragStartX = CapsuleDocking.dockedX(dock.side, a, if (wasHidden) dp(PILL_DP) else w.width)
            dragStartY = placedY
        }

        override fun move(dx: Float, dy: Float) {
            val w = window ?: return
            val a = area() ?: return
            if (!dragging) return
            val y = CapsuleDocking.fitY(dragStartY + dy.toInt(), a, w.height)
            if (isBar()) w.place(OverlayPlacement(Gravity.TOP or Gravity.CENTER_HORIZONTAL, 0, y))
            else w.place(OverlayPlacement(Gravity.TOP or Gravity.LEFT, CapsuleDocking.dragX(dragStartX + dx.toInt(), a, w.width), y))
        }

        override fun end(dx: Float, dy: Float) {
            val w = window
            val a = area()
            if (!dragging || w == null || a == null) {
                dragging = false
                return
            }
            dragging = false
            val y = CapsuleDocking.fitY(dragStartY + dy.toInt(), a, w.height)
            if (isBar()) {
                barFraction = CapsuleDocking.fraction(y, a, dp(BAR_DP))
                place()
                return
            }
            val x = CapsuleDocking.dragX(dragStartX + dx.toInt(), a, w.width)
            val base = area(ime = false) ?: a
            dock = CapsuleDocking.release(x, y, w.width, w.height, a, base)
            flags.setCapsuleDock(dock)
            wake()
            snapTo(x, y, CapsuleDocking.dockedX(dock.side, a, w.width))
        }
    }

    /** \u4e00\u9897\u90a3\u4e2a\u7a97\u53e3\u4ea4\u6765\u7684\u957f\u6309:\u5f00\u59cb\u8bf4\u3001\u624b\u6307\u79fb\u52a8\u7b97\u843d\u70b9\u3001\u677e\u5f00\u6309\u843d\u70b9\u6536\u5c3e\u3002 */
    internal val talkHold = object : OverlayHold {
        override fun start(rawX: Float, rawY: Float) = beginTalk(byTouch = true)

        override fun move(rawX: Float, rawY: Float) {
            if (talk.byTouch) talk.move(rawX, rawY, dp(TARGET_SLOP_DP))
        }

        override fun end(rawX: Float, rawY: Float) {
            if (!talk.byTouch) return
            talk.finish(CapsuleVoice.drop(rawX, rawY, talk.cancelAt, talk.editAt, dp(TARGET_SLOP_DP)))
        }

        override fun cancel() {
            if (talk.byTouch) talk.abort()
        }
    }

    internal val actions = object : CardActions {
        override fun collapse() = this@CapsuleController.collapse()
        override fun stop(runKey: String) = TaskService.cancel(context, runKey)
        override fun takeOver(runKey: String) {
            // \u548c\u901a\u77e5\u4e0a\u7684\u300c\u6211\u6765\u5904\u7406\u300d\u4e00\u6837\u5e26\u7740\u8fd9\u6b21\u7b49\u5f85\u7684\u7f16\u53f7:\u70b9\u5728\u5df2\u7ecf\u6362\u6389\u7684\u65e7\u7b49\u5f85\u4e0a\u4e0d\u7b97\u6570
            TaskService.takeOver(context, waitKey = runFor(runKey)?.takeover?.waitKey, runKey = runKey)
            collapse()
        }
        override fun resume(runKey: String) = TaskService.resume(context, runKey)
        override fun answer(runKey: String, text: String) = TaskService.answer(context, text, runKey)
        override fun approve(runKey: String, requestKey: Int) = TaskService.approve(context, requestKey, runKey)
        override fun decline(runKey: String, requestKey: Int) = TaskService.decline(context, requestKey, runKey)
        override fun openOrbit(conversationId: String) {
            open(conversationId)
            collapse()
        }
        override fun zoom(on: Boolean) = this@CapsuleController.zoom(on)
        override fun openInput() = this@CapsuleController.openInput()
        override fun draft(text: String) {
            inputUi = inputUi.copy(draft = text)
        }
        override fun send() = this@CapsuleController.send()
        override fun freshChat(fresh: Boolean) = this@CapsuleController.freshChat(fresh)
        override fun loadEarlier() = this@CapsuleController.loadEarlier()
        override fun captureScreen() = captureForCard()
        override fun dropScreen() {
            inputUi = inputUi.copy(screen = null)
        }
        override fun setFollowUpMode(mode: FollowUpMode) {
            inputUi = inputUi.copy(followUpMode = mode)
        }
        override fun askQuit() {
            closeInput()
            // \u786e\u8ba4\u5361\u7247\u6ca1\u6709\u81ea\u5df1\u7684\u6807\u9898\u680f\u53ef\u62d6,\u522b\u62ff\u4e0a\u4e00\u5f20\u5361\u7247\u7684\u4f4d\u7f6e\u5f53\u628a\u624b
            cardHandle = null
            applyDrag()
            quitConfirm = true
        }
        override fun cancelQuit() {
            quitConfirm = false
        }
        override fun quit() {
            com.orbit.assistant.OrbitQuit.quit(context)
        }
        override fun closeKeptPage() {
            keeper.close(KeptPageClose.User)
            collapse()
        }
        override fun teach() {
            val hint = inputUi.draft.trim().takeIf { it.isNotEmpty() }
            val intent = com.orbit.assistant.task.TaskService.openAppIntent(context)
                .putExtra(com.orbit.assistant.ui.MainActivity.EXTRA_OPEN_TEACH, true)
            if (hint != null) intent.putExtra(com.orbit.assistant.ui.MainActivity.EXTRA_TEACH_GOAL, hint)
            runCatching { context.startActivity(intent) }
            collapse()
        }
        override fun voiceChat() {
            val intent = com.orbit.assistant.task.TaskService.openAppIntent(context)
                .putExtra(com.orbit.assistant.ui.MainActivity.EXTRA_OPEN_VOICE_CALL, true)
            runCatching { context.startActivity(intent) }
            collapse()
        }
        override fun hideCapsule() {
            // \u548c\u8bbe\u7f6e › \u60ac\u6d6e\u80f6\u56ca\u91cc\u9009\u300c\u5173\u95ed\u300d\u540c\u4e00\u5904:\u5f00\u5173\u4e00\u53d8,render \u6309 CapsuleModel \u6536\u6389\u80f6\u56ca\u548c\u5361\u7247(hide),\u4efb\u52a1\u548c\u901a\u77e5\u4e0d\u53d7\u5f71\u54cd
            flags.setCapsuleMode(CapsuleMode.Off)
            android.widget.Toast.makeText(context, CardCopy.hiddenHint(), android.widget.Toast.LENGTH_LONG).show()
        }
    }

    internal fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), context.resources.displayMetrics).toInt()

    internal companion object {
        const val TAG = "OrbitCapsule"
        /** \u770b\u5f97\u89c1\u7684\u80f6\u56ca\u79bb\u5c4f\u5e55\u5de6\u53f3\u8fb9\u3001\u79bb\u72b6\u6001\u680f\u548c\u5e95\u90e8\u3002 */
        const val EDGE_MARGIN_DP = 12
        const val TOP_GAP_DP = 8
        /** \u80f6\u56ca\u3001\u90a3\u4e00\u6761\u8fde\u540c\u9634\u5f71\u8fb9\u7684\u7a97\u53e3\u9ad8\u5ea6(\u6309\u6bd4\u4f8b\u6446\u9ad8\u5ea6\u65f6\u7528)\u3002 */
        const val PILL_DP = 40 + 16
        const val BAR_DP = 48 + 16
        const val SNAP_MS = 220L

        const val ROTATE_SETTLE_MS = 300L
        /**
         * \u8f93\u5165\u6cd5\u4e00\u4e0b\u77ee\u4e86\u8fd9\u4e48\u591a(dp)\u624d\u5f53\u4f5c\u6362\u4e86\u9762\u677f(\u8868\u60c5\u3001\u624b\u5199\u8fd9\u7c7b),\u5361\u7247\u8ddf\u7740\u8fd8\u539f;\u62fc\u97f3\u5019\u9009\u884c\u3001\u5de5\u5177\u680f
         * \u591a\u4e00\u884c\u5c11\u4e00\u884c\u8fdc\u4e0d\u5230\u8fd9\u4e2a\u9ad8\u5ea6,\u4e0d\u8ddf,\u514d\u5f97\u6253\u5b57\u65f6\u5361\u7247\u4e00\u76f4\u53d8\u5927\u5c0f(\u89c1 [CapsuleDocking.tallestImeTop])\u3002
         */
        const val IME_SHRINK_JUMP_DP = 120
        /** \u8bf4\u8bdd\u65f6\u4e24\u4e2a\u843d\u70b9\u5404\u81ea\u5916\u6269\u591a\u5c11\u7b97\u62d6\u5230\u4e86\u3002 */
        const val TARGET_SLOP_DP = 14
        /** \u80f6\u56ca\u4e0a\u95ea\u7684\u90a3\u53e5\u505c\u591a\u4e45:\u53d1\u51fa\u4e86\u3001\u6ca1\u542c\u6e05\u3001\u51fa\u9519\u6216\u7528\u4e0d\u4e86\u3002 */
        const val NOTE_SENT_MS = 1_500L
        const val NOTE_SHORT_MS = 2_000L
        const val NOTE_LONG_MS = 3_500L
        /** \u622a\u5c4f\u524d\u6536\u8d77\u5361\u7247\u91cc\u7684\u8f93\u5165\u6cd5,\u6700\u591a\u7b49\u5b83\u8fd9\u4e48\u4e45\u4e0b\u53bb\u3002 */
        const val IME_GONE_MS = 700L
        const val IME_POLL_MS = 30L
    }
}

/** \u4e00\u9897\u548c\u5361\u7247\u4e24\u4e2a\u7a97\u53e3\u6b64\u523b\u8be5\u4e0d\u8be5\u663e\u793a;\u5361\u7247\u6536\u5c3e\u5b8c\u6210\u540e\u65e0\u8bba\u52a8\u753b\u505c\u5728\u54ea\u4e00\u5e27\u90fd\u4e0d\u80fd\u518d\u663e\u793a\u3002 */
internal data class CapsuleWindowVisibility(val capsule: Boolean, val card: Boolean)

internal fun capsuleWindowVisibility(expanded: Boolean, cardOut: Boolean, closing: Boolean): CapsuleWindowVisibility =
    CapsuleWindowVisibility(capsule = !expanded || !cardOut || closing, card = expanded)

/** \u80f6\u56ca\u4e0a\u4e34\u65f6\u95ea\u7684\u4e00\u53e5:[kind] \u5b9a\u524d\u9762\u7684\u6807\u8bb0(\u529e\u597d\u4e86\u662f\u52fe\u3001\u6ca1\u529e\u6210\u662f\u53f9\u53f7);[opensOrbit] \u65f6\u70b9\u5b83\u6253\u5f00 Orbit;[id] \u6bcf\u53e5\u4e0d\u540c(\u80f6\u56ca\u6309\u5b83\u91cd\u65b0\u5b9a\u5bbd)\u3002 */
internal data class CapsuleNote(val text: String, val kind: CapsuleKind, val opensOrbit: Boolean, val id: Int)
