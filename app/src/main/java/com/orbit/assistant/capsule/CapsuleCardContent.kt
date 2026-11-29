package com.orbit.assistant.capsule




import com.orbit.assistant.R
import com.orbit.assistant.i18n.tr
import android.graphics.Bitmap
import android.graphics.Rect
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.orbit.assistant.core.screen.user.CapturedScreen
import com.orbit.assistant.chat.ui.FollowUpMode
import androidx.compose.ui.graphics.ImageBitmap
import com.orbit.assistant.ui.theme.OrbitMotion
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.voice.HoldToTalk
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withTimeoutOrNull

internal val CardShape = RoundedCornerShape(22.dp)
internal val ScreenShape = RoundedCornerShape(14.dp)
internal val BubbleShape = RoundedCornerShape(16.dp, 16.dp, 5.dp, 16.dp)
internal val ScreenWidth = 104.dp
internal val ZoomWidth = 300.dp
internal val Title = TextStyle(fontSize = 14.5.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold)
internal val Sub = TextStyle(fontSize = 12.sp, lineHeight = 16.sp)
internal val Body = TextStyle(fontSize = 13.5.sp, lineHeight = 20.sp)
internal val Strong = Body.copy(fontWeight = FontWeight.SemiBold)
internal val Step = TextStyle(fontSize = 13.sp, lineHeight = 18.sp)

/** \u5361\u7247\u4e0a\u7684\u56fa\u5b9a\u8bf4\u6cd5(\u6309\u94ae\u3001\u94fe\u63a5\u3001\u8bfb\u5c4f\u63cf\u8ff0)\u3002 */
object CardCopy {
    val STOP: String get() = tr(R.string.chat_stop)
    val TAKE_OVER: String get() = tr(R.string.action_take_over)
    val RESUME: String get() = tr(R.string.chat_continue)
    val APPROVE_ONCE_ONLY: String get() = tr(R.string.card_approve_once)
    val DECLINE: String get() = tr(R.string.action_decline)
    val SEE_PROCESS: String get() = tr(R.string.card_see_process)
    val BACK_TO_ORBIT: String get() = tr(R.string.card_back_to_orbit)
    val SEND: String get() = tr(R.string.chat_send)
    val NEW_CHAT: String get() = tr(R.string.chat_new)
    val CONTINUE_LAST: String get() = tr(R.string.card_continue_last)
    val COLLAPSE: String get() = tr(R.string.collapse)
    val SCREEN: String get() = tr(R.string.card_screen)
    val SCREEN_LABEL: String get() = tr(R.string.card_screen_label)
    val ZOOMED: String get() = tr(R.string.card_zoomed)
    val ZOOM_HINT: String get() = tr(R.string.card_zoom_hint)
    val HIDE_CAPSULE: String get() = tr(R.string.capsule_hide)

    /** \u5173\u6389\u80f6\u56ca\u540e\u7684\u63d0\u793a:\u5230\u54ea\u91cc\u91cd\u65b0\u6253\u5f00(\u300c\u8bbe\u7f6e › \u60ac\u6d6e\u80f6\u56ca\u300d,\u540d\u5b57\u548c\u8bbe\u7f6e\u91cc\u7684\u4e00\u81f4)\u3002 */
    fun hiddenHint(): String = tr(R.string.capsule_hidden_hint, tr(R.string.settings_title), tr(R.string.capsule_settings_title))
}

/** \u5361\u7247\u4e0a\u7684\u6309\u94ae;\u90fd\u8f6c\u6210\u4efb\u52a1\u670d\u52a1\u73b0\u6709\u7684\u52a8\u4f5c(\u89c1 [CapsuleController])\u3002[runKey] \u662f\u6309\u4e0b\u65f6\u90a3\u4ef6\u4e8b\u7684\u7f16\u53f7\u3002 */
interface CardActions {
    fun collapse()
    fun stop(runKey: String)
    fun takeOver(runKey: String)
    fun resume(runKey: String)
    fun answer(runKey: String, text: String)
    fun approve(runKey: String, requestKey: Int)
    fun decline(runKey: String, requestKey: Int)
    fun openOrbit(conversationId: String)
    fun zoom(on: Boolean)
    /** \u70b9\u4e86\u5e95\u90e8\u7684\u8f93\u5165\u6846:\u8fd9\u65f6\u6d6e\u5c42\u624d\u6539\u6210\u80fd\u63a5\u6536\u952e\u76d8\u3002 */
    fun openInput()
    fun draft(text: String)
    /** \u53d1\u51fa\u8f93\u5165\u6846\u91cc\u7684\u8bdd(\u4ea4\u7ed9\u8c01\u89c1 [CapsuleCards.input])\u3002 */
    fun send()
    /** \u7a7a\u95f2\u5361\u7247:[fresh] \u4e3a true \u5f00\u65b0\u5bf9\u8bdd,false \u63a5\u7740\u6700\u8fd1\u7684\u5bf9\u8bdd\u3002 */
    fun freshChat(fresh: Boolean)
    /** \u5bf9\u8bdd\u5361\u7247\u6eda\u5230\u4e86\u9876:\u5f80\u524d\u591a\u52a0\u8f7d\u51e0\u8f6e\u3002 */
    fun loadEarlier()
    /** \u8f93\u5165\u6846\u5de6\u8fb9\u7684\u622a\u5c4f\u6309\u94ae:\u5361\u7247\u5148\u85cf\u8d77\u6765,\u622a\u4e0b\u7528\u6237\u6b64\u523b\u7684\u5c4f\u5e55,\u6302\u5728\u8f93\u5165\u6846\u4e0a\u9762\u3002 */
    fun captureScreen()
    /** \u9644\u4ef6\u6761\u4e0a\u7684 ×:\u4e0d\u8981\u8fd9\u5f20\u622a\u56fe\u3002 */
    fun dropScreen()
    /** \u7559\u5728\u540e\u53f0\u8fd0\u884c\u7684\u90a3\u4e00\u9875\u7684\u5361\u7247\u4e0a\u7684\u300c\u5173\u95ed\u7f51\u9875\u300d\u3002 */
    fun closeKeptPage() {}
    /** \u5361\u7247\u6700\u5e95\u4e0b\u7684\u300c\u5173\u95ed\u60ac\u6d6e\u80f6\u56ca\u300d:\u8bbe\u7f6e\u91cc\u7684\u5f00\u5173\u6539\u6210\u5173\u95ed,\u80f6\u56ca\u548c\u5361\u7247\u5f53\u573a\u6536\u6389(\u4efb\u52a1\u7167\u5e38\u8dd1\u3001\u7167\u5e38\u53d1\u901a\u77e5)\u3002 */
    fun hideCapsule() {}
    /** \u7a7a\u95f2\u5361\u7247\u4e0a\u7684\u300c\u6559 Orbit\u300d\u3002 */
    fun teach() {}
    /** \u7a7a\u95f2\u5361\u7247\u4e0a\u7684\u300c\u8bed\u97f3\u804a\u5929\u300d:\u6253\u5f00 Orbit \u76f4\u8fdb\u901a\u8bdd\u9875\u3002 */
    fun voiceChat() {}
    /** \u80f6\u56ca\u5361\u7247\u91cc\u5207\u6362\u300c\u5f15\u5bfc / \u6392\u961f\u300d\u3002 */
    fun setFollowUpMode(mode: FollowUpMode) {}
    /** \u6807\u9898\u680f\u7684\u7535\u6e90\u6309\u94ae:\u5728\u5361\u7247\u91cc\u6362\u6210\u300c\u5b8c\u5168\u9000\u51fa\u300d\u7684\u786e\u8ba4,\u4e0d\u9a6c\u4e0a\u9000\u3002 */
    fun askQuit() {}
    /** \u9000\u51fa\u786e\u8ba4\u91cc\u7684\u300c\u53d6\u6d88\u300d:\u56de\u5230\u521a\u624d\u90a3\u5f20\u5361\u7247\u3002 */
    fun cancelQuit() {}
    /** \u9000\u51fa\u786e\u8ba4\u91cc\u7684\u300c\u9000\u51fa\u300d:\u771f\u6b63\u5b8c\u5168\u9000\u51fa Orbit\u3002 */
    fun quit() {}
}

/** \u622a\u4e0b\u6765\u3001\u6302\u5728\u8f93\u5165\u6846\u4e0a\u9762\u7b49\u7740\u53d1\u7684\u4e00\u5c4f:[thumb] \u662f\u7f29\u7565\u56fe(\u4e0d\u8ba9\u622a\u56fe\u7684\u9875\u9762\u6ca1\u6709)\u3002 */
data class PendingScreen(val shot: CapturedScreen, val thumb: ImageBitmap?)

/**
 * \u5361\u7247\u5e95\u90e8\u8f93\u5165\u6846\u6b64\u523b\u7684\u6837\u5b50:[open] \u65f6\u662f\u80fd\u6253\u5b57\u7684\u6846(\u6d6e\u5c42\u80fd\u63a5\u6536\u952e\u76d8),\u5426\u5219\u662f\u4e00\u884c\u63d0\u793a,\u70b9\u4e86\u624d\u6253\u5f00;
 * [screen] \u662f\u622a\u4e0b\u6765\u6302\u5728\u4e0a\u9762\u7684\u90a3\u4e00\u5c4f(\u968f\u4e0b\u4e00\u53e5\u53d1\u51fa,\u53ea\u53d1\u5b83\u4e5f\u884c)\u3002
 */
data class CardInputUi(val open: Boolean = false, val draft: String = "", val screen: PendingScreen? = null,
    /** \u4efb\u52a1\u8fdb\u884c\u4e2d\u8fd9\u53e5\u8bdd\u4ea4\u7ed9\u8c01;\u5361\u7247\u6536\u8d77\u6216\u53d1\u9001\u540e\u56de\u5230\u5f15\u5bfc\u3002 */
    val followUpMode: FollowUpMode = FollowUpMode.Steer) {
    /** \u5199\u4e86\u5b57\u6216\u6302\u7740\u4e00\u5c4f:\u53ef\u4ee5\u53d1\u3002 */
    val canSend: Boolean get() = draft.isNotBlank() || screen != null

    /** \u5361\u7247\u6536\u8d77\u3001\u80f6\u56ca\u85cf\u8d77\u65f6:\u8f93\u5165\u6846\u6536\u8d77,\u622a\u4e0b\u7684\u90a3\u4e00\u5c4f\u4e0d\u7559,\u6ca1\u53d1\u51fa\u7684\u5b57\u7559\u7740,\u4e0b\u6b21\u5c55\u5f00\u63a5\u7740\u6539\u3002 */
    fun collapsed(): CardInputUi = CardInputUi(draft = draft)

    /** \u8bf4\u7684\u8bdd\u63a5\u5728\u6ca1\u53d1\u51fa\u7684\u5b57\u540e\u9762(\u548c\u5bf9\u8bdd\u9875\u8f93\u5165\u6846\u540c\u4e00\u4e2a\u63a5\u6cd5)\u3002 */
    fun withSpoken(text: String): CardInputUi = copy(draft = HoldToTalk.join(draft, text))
}

/**
 * \u70b9\u5f00\u80f6\u56ca\u7684\u5361\u7247,\u4e0d\u5e26\u72b6\u6001,\u53ea\u8bf4\u4e00\u4ef6\u4e8b(\u6311\u54ea\u4ef6\u89c1 [CapsuleCards.of])\u3002
 * \u4efb\u52a1\u5361\u7247([CardView.Detail])\u5de6\u8fb9\u662f\u865a\u62df\u5c4f\u5c0f\u753b\u9762 [preview](\u53ea\u6709\u90a3\u4ef6\u4e8b\u6709\u753b\u9762\u65f6\u624d\u6709),\u53f3\u8fb9\u6309\u72b6\u6001\u653e\u6b65\u9aa4\u3001\u8981\u4f60\u505a\u7684\u4e8b\u548c\u6309\u94ae;
 * \u5bf9\u8bdd\u5361\u7247([CardView.Chat])\u662f\u90a3\u4e2a\u5bf9\u8bdd\u7684\u6765\u56de [thread](\u8fd8\u5728\u8bfb\u65f6\u4e3a null,\u4e2d\u95f4\u5148\u7a7a\u7740)\u3002
 * \u5bf9\u8bdd\u5361\u7247\u56fa\u5b9a [height] \u9ad8(\u770b\u5f97\u89c1\u7684\u5361\u7247,\u4e0d\u542b\u9634\u5f71\u8fb9;\u4e0d\u7ed9\u65f6\u6309\u5c4f\u5e55\u9ad8\u5ea6\u7684 [CardDocking.SHARE]),\u4e0d\u968f\u5185\u5bb9\u53d8;\u4efb\u52a1\u5361\u7247
 * \u6309\u5185\u5bb9\u9ad8\u3001\u6700\u591a [height],\u4e0b\u9762\u4e0d\u7559\u7a7a——\u4efb\u52a1\u5361\u7247\u4e2d\u95f4\u90a3\u6bb5\u53d6\u5c0f\u753b\u9762(\u6309\u753b\u9762\u7684\u5bbd\u9ad8\u6bd4)\u548c\u53f3\u8fb9\u6587\u5b57\u91cc\u9ad8\u7684\u90a3\u4e2a\u3002\u5e72\u6d3b\u4e2d\u7684\u6b65\u9aa4\u6700\u591a\u548c\u5c0f\u753b\u9762
 * \u4e00\u6837\u9ad8(\u8fd8\u6ca1\u6709\u753b\u9762\u65f6\u6309\u4e3b\u5c4f\u7684\u5bbd\u9ad8\u6bd4\u7b97,\u753b\u9762\u6765\u4e86\u5361\u7247\u4e0d\u8df3),\u6b65\u9aa4\u518d\u591a\u5361\u7247\u4e5f\u4e0d\u53d8\u9ad8:\u6700\u65b0\u4e00\u6b65\u5728\u5e95\u4e0b,\u65e7\u7684\u5f80\u4e0a\u6eda\u7740\u770b;\u522b\u7684\u5185\u5bb9\u653e\u4e0d\u4e0b\u5c31\u5728\u91cc\u9762\u6eda,
 * \u8981\u4f60\u70b9\u7684\u6309\u94ae\u548c\u8f93\u5165\u6846\u56fa\u5b9a\u5728\u4e0b\u9762\u3002\u9ad8\u5ea6\u53d8\u4e86(\u6362\u5361\u7247\u3001\u5185\u5bb9\u53d8\u4e86)\u65f6\u4e00\u4e0b\u5230\u4f4d:\u6d6e\u5c42\u7a97\u53e3\u8ddf\u7740\u5185\u5bb9\u5927\u5c0f,\u53ea\u53d8\u4e00\u6b21,\u4e0d\u9010\u5e27\u6539\u7a97\u53e3;\u4e0a\u8fb9\u4e0d\u52a8(\u89c1 [CardDocking])\u3002
 * \u5c55\u5f00\u3001\u6536\u8d77\u7684\u52a8\u6548\u5728\u5916\u9762\u5957([OverlayMotion])\u3002
 * [onHandle] \u62a5\u6807\u9898\u680f\u5728\u7a97\u53e3\u91cc\u7684\u4f4d\u7f6e(\u50cf\u7d20):\u6309\u7740\u5b83\u80fd\u62d6\u5361\u7247\u3002
 * [zoomed] \u65f6\u6574\u5f20\u6362\u6210\u653e\u5927\u7684\u753b\u9762,\u70b9\u4e00\u4e0b\u56de\u6765\u3002[elapsed] \u628a\u5f00\u59cb\u65f6\u523b\u6362\u6210\u7528\u65f6(\u6bcf\u79d2\u66f4\u65b0)\u3002
 */
@Composable
fun CapsuleCard(
    card: CardView,
    preview: Bitmap?,
    zoomed: Boolean,
    actions: CardActions,
    elapsed: @Composable (Long?) -> String?,
    modifier: Modifier = Modifier,
    input: CardInputUi = CardInputUi(),
    thread: ChatThread? = null,
    height: Dp = Dp.Unspecified,
    onHandle: (Rect) -> Unit = {},
    /** \u8fd9\u4e2a\u5bf9\u8bdd\u660e\u786e\u6392\u961f\u3001\u8fd8\u6ca1\u5f00\u59cb\u7684\u4ef6\u6570;\u5361\u7247\u4e0a\u663e\u793a\u4e00\u884c,\u70b9\u5b83\u5230\u5bf9\u8bdd\u9875\u7ba1\u7406\u3002 */
    queuedCount: Int = 0,
    onQueued: (() -> Unit)? = null,
) {
    val field = CapsuleCards.input(card)
    // \u4efb\u52a1\u8fd8\u5728\u8fdb\u884c(\u5e72\u6d3b\u4e2d\u3001Orbit \u95ee\u4f60\u3001\u7b49\u6761\u4ef6)\u65f6,\u505c\u6b62\u548c\u5bf9\u8bdd\u9875\u4e00\u6837\u653e\u5728\u8f93\u5165\u6846\u53f3\u8fb9,\u4e0d\u53e6\u5360\u4e00\u4e2a\u6309\u94ae
    val stopKey = CapsuleCards.stopKey(card)
    val h = if (height == Dp.Unspecified) (LocalConfiguration.current.screenHeightDp * CardDocking.SHARE).dp else height
    val report by rememberUpdatedState(onHandle)
    val handle = Modifier.testTag("capsule-header").onGloballyPositioned { c ->
        val b = c.boundsInWindow()
        report(Rect(b.left.toInt(), b.top.toInt(), b.right.toInt(), b.bottom.toInt()))
    }
    val inputRow: @Composable () -> Unit = {
        field?.let { InputRow(it, input, actions, stop = stopKey?.let { k -> { actions.stop(k) } }) }
    }
    Box(modifier.padding(CapsuleShadowRoom)) {
        when {
            zoomed && preview != null -> Zoomed(preview, actions)
            card is CardView.Detail -> Detail(card, preview, actions, elapsed, h, handle, inputRow, queuedCount, onQueued)
            card is CardView.Chat -> ChatCard(card, thread, actions, elapsed, h, handle, inputRow, queuedCount, onQueued)
            card is CardView.Kept -> KeptCard(card, preview, actions, h, handle)
        }
    }
}

/**
 * \u6d6e\u5c42\u91cc\u7684\u4e1c\u897f\u51fa\u73b0\u3001\u6536\u8d77\u7684\u52a8\u6548(\u5361\u7247\u5c55\u5f00\u6536\u8d77,\u6536\u8d77\u540e\u4e00\u9897\u56de\u5230\u8fb9\u4e0a):\u6d6e\u5c42\u7a97\u53e3\u4e00\u4e0b\u5c31\u662f\u6700\u540e\u7684\u5927\u5c0f\u548c\u4f4d\u7f6e,\u91cc\u9762\u7684\u4e1c\u897f\u53ea\u9760\u56fe\u5c42\u7684
 * \u7f29\u653e\u548c\u900f\u660e\u5ea6\u4ece [origin] \u90a3\u8fb9\u957f\u51fa\u6765(\u6309\u6b64\u523b\u7684\u5927\u5c0f\u7ed9\u51fa\u65b9\u4f4d,\u4f8b\u5982\u5361\u7247\u4ece\u80f6\u56ca\u90a3\u8fb9),\u771f\u5f00\u59cb\u51fa\u6765\u65f6\u8c03 [onOpened];
 * [open] \u53d8\u6210 false \u65f6\u7f29\u56de\u90a3\u8fb9\u3001\u6de1\u6389,\u505a\u5b8c\u8c03 [onClosed]\u3002
 * \u53ea\u52a8\u56fe\u5c42,\u4e0d\u6539\u5e03\u5c40,\u4e5f\u5c31\u4e0d\u9010\u5e27\u6539\u7a97\u53e3\u3002\u5173\u4e86\u52a8\u753b\u65f6\u76f4\u63a5\u5230\u4f4d,\u6536\u8d77\u65f6\u9a6c\u4e0a\u8c03 [onClosed]\u3002
 * \u5c55\u5f00\u3001\u6536\u8d77\u90fd\u7b49\u4e0d\u4e86\u6ca1\u5b8c\u6ca1\u4e86\u7684\u5e27:\u6d6e\u5c42\u6536\u4e0d\u5230\u4e0b\u4e00\u5e27\u65f6\u8d85\u65f6\u5c31\u4f4d(\u89c1 [runOverlayOpen]\u3001[runOverlayClose]),\u4e0d\u628a\u5361\u7247\u7559\u5728\u534a\u5f00\u3002
 */
@Composable
fun OverlayMotion(
    open: Boolean, origin: (Size) -> TransformOrigin, onClosed: () -> Unit, onOpened: () -> Unit = {}, content: @Composable () -> Unit,
) {
    val still = OrbitTheme.reduceMotion
    val shown = remember { Animatable(if (still) 1f else 0f) }
    val closed by rememberUpdatedState(onClosed)
    val opened by rememberUpdatedState(onOpened)
    val from by rememberUpdatedState(origin)
    LaunchedEffect(open, still) {
        if (open) {
            if (still) {
                shown.snapTo(1f)
                opened()
            } else {
                var openedCalled = false
                var finished = false
                runOverlayOpen(still) {
                    // \u521a\u51fa\u6765\u90a3\u4e00\u5e27\u8981\u6392\u7248\u3001\u7a97\u53e3\u6362\u5927\u5c0f,\u6700\u6162:\u7b49\u5b83\u753b\u5b8c\u518d\u8d77\u6b65,\u52a8\u753b\u7684\u5934\u51e0\u5e27\u4e0d\u88ab\u5b83\u5403\u6389
                    if (shown.value == 0f) repeat(SETTLE_FRAMES) { withFrameNanos { } }
                    openedCalled = true
                    opened()
                    shown.animateTo(1f, tween(CARD_IN_MS, easing = OrbitMotion.Decelerate))
                    finished = true
                }
                // \u5e27\u505c\u4e86(\u6d6e\u5c42\u6536\u4e0d\u5230\u4e0b\u4e00\u5e27)\u65f6\u4e0a\u9762\u8d70\u4e0d\u5b8c:\u503c\u5f52\u4f4d\u3001\u56de\u8c03\u8865\u4e0a,\u5361\u7247\u4e0d\u7559\u5728\u534a\u5f00\u7684\u7f29\u653e\u4e0a,\u7a97\u53e3\u72b6\u6001\u4e5f\u4e0d\u5361\u5728 opening(#323)
                if (!finished) shown.snapTo(1f)
                if (!openedCalled) opened()
            }
        } else {
            runOverlayClose(still) {
                shown.animateTo(0f, tween(CARD_OUT_MS, easing = FastOutLinearInEasing))
                // \u8ba9\u5b8c\u5168\u770b\u4e0d\u89c1\u7684\u90a3\u4e00\u5e27\u5148\u753b\u51fa\u6765,\u518d\u6362\u5185\u5bb9\u3001\u632a\u7a97\u53e3,\u4e0d\u7559\u4e00\u5e27\u534a\u900f\u660e\u7684\u5361\u7247
                withFrameNanos { }
            }
            // \u52a8\u753b\u5e27\u505c\u4e86\u4e5f\u4e0d\u80fd\u628a\u4e2d\u95f4\u5e27\u6c38\u8fdc\u7559\u5728\u5c4f\u4e0a;\u6536\u5c3e\u56de\u8c03\u8d1f\u8d23\u6362\u5185\u5bb9\u3001\u6536\u56de\u7a97\u53e3\u72b6\u6001\u3002
            if (!still) shown.snapTo(0f)
            closed()
        }
    }
    Box(
        Modifier.graphicsLayer {
            val v = shown.value
            val scale = CARD_FROM_SCALE + (1f - CARD_FROM_SCALE) * v
            scaleX = scale
            scaleY = scale
            // \u900f\u660e\u5ea6\u8d70\u5f97\u6bd4\u7f29\u653e\u5feb:\u4e00\u51fa\u6765\u5c31\u770b\u5f97\u6e05,\u6536\u8d77\u65f6\u6700\u540e\u624d\u6de1\u5b8c
            alpha = (v * 2f).coerceAtMost(1f)
            transformOrigin = from(size)
        },
    ) { content() }
}

/**
 * \u7b49\u6536\u8d77\u52a8\u753b\u548c\u6700\u540e\u4e00\u5e27,\u4f46\u6d6e\u5c42\u62ff\u4e0d\u5230\u540e\u7eed\u5e27\u65f6\u4e5f\u5fc5\u987b\u6536\u5c3e\u3002\u7b49\u5f85\u65f6\u957f\u8ddf\u968f\u7cfb\u7edf\u7684\u52a8\u753b\u901f\u5ea6;
 * \u6781\u5927\u7684\u6162\u52a8\u4f5c\u500d\u7387\u6700\u591a\u6309\u5341\u500d\u7b97,\u907f\u514d\u7a97\u53e3\u72b6\u6001\u65e0\u9650\u671f\u505c\u5728 closing\u3002
 */
internal suspend fun runOverlayClose(reduceMotion: Boolean, animate: suspend () -> Unit) {
    if (reduceMotion) return
    val scale = currentCoroutineContext()[MotionDurationScale]?.scaleFactor
        ?.takeIf { it.isFinite() && it > 0f }?.coerceAtMost(10f) ?: 1f
    withTimeoutOrNull((CARD_OUT_MS * scale).toLong() + CLOSE_GRACE_MS) { animate() }
}

/**
 * \u7b49\u5c55\u5f00\u52a8\u753b\u8d70\u5b8c,\u4f46\u6d6e\u5c42\u62ff\u4e0d\u5230\u540e\u7eed\u5e27\u65f6\u4e5f\u5fc5\u987b\u843d\u4f4d:\u4e0e\u6536\u8d77([runOverlayClose])\u540c\u4e00\u5f62\u72b6,\u5e27\u505c\u8d85\u65f6\u540e\u7531\u8c03\u7528\u5904
 * \u76f4\u63a5\u628a\u503c\u5f52\u4f4d\u5e76\u8865\u4e0a\u5c55\u5f00\u56de\u8c03\u3002\u7b49\u5f85\u65f6\u957f\u8ddf\u968f\u7cfb\u7edf\u7684\u52a8\u753b\u901f\u5ea6;\u6781\u5927\u7684\u6162\u52a8\u4f5c\u500d\u7387\u6700\u591a\u6309\u5341\u500d\u7b97,\u907f\u514d\u5361\u5728\u4e2d\u95f4\u7f29\u653e\u7684\u65f6\u95f4\u65e0\u9650\u957f\u3002
 */
internal suspend fun runOverlayOpen(reduceMotion: Boolean, animate: suspend () -> Unit) {
    if (reduceMotion) return
    val scale = currentCoroutineContext()[MotionDurationScale]?.scaleFactor
        ?.takeIf { it.isFinite() && it > 0f }?.coerceAtMost(10f) ?: 1f
    withTimeoutOrNull((CARD_IN_MS * scale).toLong() + OPEN_GRACE_MS) { animate() }
}

private const val CARD_IN_MS = 240
private const val CARD_OUT_MS = 180
private const val CLOSE_GRACE_MS = 500L
private const val OPEN_GRACE_MS = 500L
private const val CARD_FROM_SCALE = 0.6f
private const val SETTLE_FRAMES = 2

/** \u5361\u7247\u6b64\u523b\u7684\u7f29\u653e\u6863\u4f4d:\u7531 [CapsuleController] \u968f\u8bbe\u7f6e\u6d41\u88c5\u8fdb(\u7f29\u653e\u672c\u8eab\u9760\u6362 [LocalDensity],\u89c1 [Density.zoomed])\u3002 */
val LocalCapsuleCardScale = staticCompositionLocalOf { CapsuleCardScale.DEFAULT }

/** \u5361\u7247\u7f29\u653e:dp \u4e0e sp \u7b49\u6bd4\u653e\u5927(\u54ea\u4e2a\u5206\u91cf\u8d77\u4f5c\u7528\u4ee5 CapsuleCardScaleDensityTest \u7684\u5b9e\u6d4b\u4e3a\u51c6)\u3002 */
internal fun Density.zoomed(factor: Float): Density = Density(density * factor, fontScale * factor)

@Composable
internal fun cardWidth() = LocalCapsuleCardScale.current.width(LocalConfiguration.current.screenWidthDp)
