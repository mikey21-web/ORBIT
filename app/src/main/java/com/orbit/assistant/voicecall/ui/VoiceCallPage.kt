package com.orbit.assistant.voicecall.ui

import com.orbit.assistant.core.frontdesk.DeskTaskPhase
import android.text.format.DateFormat
import android.view.View
import android.view.ViewParent
import android.view.Window
import android.view.WindowManager
import androidx.compose.animation.animateContentSize
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.delay
import com.orbit.assistant.capsule.sameFrame
import com.orbit.assistant.capsule.previewFrames
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.Image
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.orbit.assistant.R
import com.orbit.assistant.chat.ui.ChatCopy
import com.orbit.assistant.ui.MarkdownModel
import com.orbit.assistant.ui.MarkdownText
import com.orbit.assistant.ui.theme.OrbitColors
import com.orbit.assistant.ui.theme.OrbitIcons
import com.orbit.assistant.ui.theme.OrbitShapes
import com.orbit.assistant.ui.theme.OrbitSize
import com.orbit.assistant.ui.theme.OrbitSpace
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.ui.theme.OrbitType
import com.orbit.assistant.voicecall.RouteDevice
import com.orbit.assistant.voicecall.VoiceCallFeedItem
import com.orbit.assistant.voicecall.VoiceCallState
import com.orbit.assistant.voicecall.VoiceCallTurn
import com.orbit.assistant.voicecall.voiceCallStatusText
import com.orbit.assistant.chat.ConversationCall
import com.orbit.assistant.chat.ui.callTime
import kotlin.math.abs
import kotlin.math.sin

/**
 * \u8bed\u97f3\u901a\u8bdd\u9875:\u53ea\u653e\u8fd9\u4e00\u901a(\u6574\u6761\u5bf9\u8bdd\u5728\u804a\u5929\u9875\u91cc,\u901a\u8bdd\u91cc\u8bf4\u7684\u4e00\u53e5\u53e5\u4e5f\u6392\u5728\u90a3\u91cc)\u3002\u9875\u9762\u6808\u91cc\u7684\u4e00\u9875,\u8ddf\u968f App \u7684\u6d45/\u6df1\u8272\u4e0e\u5f3a\u8c03\u8272\u3002
 *
 * \u9876\u680f:\u6536\u8d77 ⌄ + \u5c0f\u70b9\u9635\u7403(\u5f62\u6001\u968f\u72b6\u6001)+\u300c\u548c Orbit \u901a\u8bdd\u4e2d\u300d\u4e0e\u4e00\u53e5\u72b6\u6001(\u5728\u542c\u4f60\u8bf4 / \u5728\u60f3 / Orbit \u5728\u8bf4 /
 * \u6b63\u5728\u529e\u4e8b / \u5df2\u9759\u97f3;\u7ec8\u6001\u662f\u7ed3\u675f\u6216\u51fa\u9519\u6587\u6848)\u3002\u4e2d\u95f4\u662f\u5bf9\u8bdd\u6d41:\u4f60\u8bf4\u7684\u3001Orbit \u8bf4\u7684\u5b9e\u65f6\u6210\u6c14\u6ce1(\u8bf4\u5230\u4e00\u534a\u7684\u534a\u900f\u660e),
 * \u529e\u4e8b\u662f\u6b65\u9aa4\u5361,\u51fa\u9519\u662f\u5e26\u300c\u91cd\u8bd5\u300d\u7684\u5361,\u8fd8\u6ca1\u4eba\u5f00\u53e3\u65f6\u5c45\u4e2d\u653e\u4e00\u9897\u5927\u7403\u3002\u5e95\u90e8\u63a7\u5236\u53f0:\u58f0\u6ce2\u6761 + \u9759\u97f3 / \u6253\u5b57 /
 * \u6302\u65ad(\u5e26\u8ba1\u65f6)/ \u514d\u63d0;\u7ed3\u675f\u540e\u63a7\u5236\u53f0\u6362\u6210\u300c\u56de\u5230\u804a\u5929\u300d\u3002\u901a\u8bdd\u8bb0\u5f55\u548c\u901a\u8bdd\u8bbe\u7f6e\u4ece\u804a\u5929\u9875\u53f3\u4e0a\u89d2\u7684 ⋯ \u8fdb\u3002
 *
 * \u9875\u9762\u53ea\u8ba4 [VoiceCallHolder] \u91cc\u5404\u8def\u72b6\u6001\u6d41,\u4e0d\u4f9d\u8d56\u524d\u53f0\u670d\u52a1\u5728\u4f4d(\u89c1 [VoiceCallController])\u3002
 */
@Composable
fun VoiceCallPage(
    call: VoiceCallHolder,
    onCollapse: () -> Unit,
    onOpenTask: (VoiceCallFeedItem.Task) -> Unit = {},
    /** \u8fd9\u4e2a\u5bf9\u8bdd\u7684\u901a\u8bdd\u8bb0\u5f55,\u542b\u8fd9\u4e00\u901a\u3002 */
    calls: List<ConversationCall> = emptyList(),
    /** \u70b9\u4e86\u901a\u8bdd\u8bb0\u5f55\u91cc\u7684\u4e00\u6761(\u6216\u9875\u9876\u300c\u4e0a\u6b21\u901a\u8bdd\u300d):\u5230\u804a\u5929\u91cc\u90a3\u4e00\u901a\u5f00\u5934\u3002 */
    onOpenRecord: (callId: String) -> Unit = {},
) {
    val context = LocalContext.current
    val last = calls.lastOrNull { it.id != call.callId }
    Box(Modifier.fillMaxSize()) {
        val session = call.session
        val state by session.state.collectAsState()
        val turn by session.turn.collectAsState()
        val muted by session.muted.collectAsState()
        val micLevel by session.micLevel.collectAsState()
        val speakerLevel by session.speakerLevel.collectAsState()
        val busy by call.busy.collectAsState()
        val items by call.feed.items.collectAsState()
        val screens by call.screens.collectAsState()
        val device by call.audioRoute.route.collectAsState()
        val clock = rememberCallClock(state)
        val startedAt = rememberStartedAt(state)
        val active = state is VoiceCallState.Active
        val level = when {
            !active -> 0f
            turn == VoiceCallTurn.Speaking -> speakerLevel
            muted -> 0f
            else -> micLevel
        }
        val shape = when {
            state is VoiceCallState.Connecting || state is VoiceCallState.MicCheck -> VoiceCallShape.Web
            busy -> VoiceCallShape.Orbits
            level > VOICE_WAVE_LEVEL -> VoiceCallShape.Wave
            else -> VoiceCallShape.Globe
        }
        val c = OrbitTheme.colors
        val ballColors = ballColors(c, failed = state is VoiceCallState.Failed)
        CallPage(
            onCollapse = onCollapse,
            header = {
                VoiceCallBall(shape, level, Modifier.size(34.dp), dotCount = 110, dotRadius = 0.055f, near = ballColors.first, far = ballColors.second)
            },
            status = statusLine(state, turn, muted, busy),
            statusColor = when (state) {
                is VoiceCallState.Active -> c.ok
                is VoiceCallState.Failed -> c.bad
                else -> c.ink3
            },
        ) {
            WatchedScreen(call, items, screens)
            Box(Modifier.weight(1f).fillMaxWidth()) {
                CallFeed(
                    items = items,
                    startedAt = startedAt,
                    failedText = (state as? VoiceCallState.Failed)?.let { voiceCallStatusText(it) },
                    endedText = (state as? VoiceCallState.Ended)?.let { stringResource(R.string.voicecall_ended_after, voiceCallStatusText(it), clock) },
                    onRetry = session::retry,
                    screens = screens,
                    onOpenTask = onOpenTask,
                    onWatch = { call.watching = it },
                    lastCall = last?.let { stringResource(R.string.voicecall_last_call, callTime(context, it.startMs)) to { onOpenRecord(it.id) } },
                )
                // \u8fd8\u6ca1\u4eba\u5f00\u53e3:\u4e2d\u95f4\u653e\u4e00\u9897\u5927\u7403,\u522b\u8ba9\u9875\u9762\u7a7a\u7740
                if (items.isEmpty() && state !is VoiceCallState.Failed && state !is VoiceCallState.Ended) {
                    VoiceCallBall(
                        shape, level, Modifier.align(Alignment.Center).size(200.dp).testTag("voicecall-ball-${shape.name}"),
                        near = ballColors.first, far = ballColors.second,
                    )
                }
            }
            if (state is VoiceCallState.Ended) {
                PillButton(stringResource(R.string.voicecall_back_to_chat), Modifier.navigationBarsPadding().padding(16.dp).testTag("voicecall-back"), onCollapse)
            } else {
                CallDock(
                    active = active,
                    muted = muted,
                    speakerOn = device == RouteDevice.Speaker,
                    level = level,
                    orbitSpeaking = turn == VoiceCallTurn.Speaking,
                    clock = clock,
                    onMute = { session.setMuted(!muted) },
                    onSpeaker = { call.audioRoute.setSpeakerRequested(device != RouteDevice.Speaker) },
                    onSend = session::sendUserText,
                    onHangup = session::hangup,
                )
            }
        }
    }
}

/** \u9876\u680f\u90a3\u4e00\u53e5:\u63a5\u901a\u540e\u8bf4\u8f6e\u5230\u8c01,\u5176\u4f59\u65f6\u5019\u5c31\u662f\u8fde\u63a5/\u7ed3\u675f/\u51fa\u9519\u6587\u6848\u3002 */
@Composable
private fun statusLine(state: VoiceCallState, turn: VoiceCallTurn, muted: Boolean, busy: Boolean): String = when {
    state !is VoiceCallState.Active -> voiceCallStatusText(state)
    muted -> stringResource(R.string.voicecall_status_muted)
    turn == VoiceCallTurn.Speaking -> stringResource(R.string.voicecall_status_speaking)
    // \u5728\u529e\u4e8b\u65f6\u5b83\u7b49\u7684\u662f\u4efb\u52a1,\u4e0d\u662f\u5728\u60f3:\u4f18\u5148\u8bf4\u300c\u6b63\u5728\u529e\u4e8b · \u53ef\u4ee5\u63a5\u7740\u804a\u300d
    busy -> stringResource(R.string.voicecall_status_working)
    turn == VoiceCallTurn.Thinking -> stringResource(R.string.voicecall_status_thinking)
    else -> stringResource(R.string.voicecall_status_listening)
}

/** \u70b9\u9635\u7403\u7684\u8fd1/\u8fdc\u8272:\u5f3a\u8c03\u8272\u7cfb,\u8fd1\u5904\u4eae\u3001\u8fdc\u5904\u878d\u8fdb\u5e95\u8272;\u51fa\u9519\u6362\u6210\u9519\u8bef\u8272\u3002 */
private fun ballColors(c: OrbitColors, failed: Boolean): Pair<Color, Color> {
    val tone = if (failed) c.bad else c.accent
    return if (c.isDark) lerp(tone, Color.White, 0.45f) to lerp(c.bg, tone, 0.35f)
    else tone to lerp(c.bg, tone, 0.22f)
}

/** \u901a\u8bdd\u8ba1\u65f6:\u63a5\u901a\u540e\u8d70,\u7ed3\u675f/\u5931\u8d25\u505c\u5728\u6700\u540e\u7684\u503c(\u90a3\u662f\u8fd9\u901a\u7684\u65f6\u957f)\u3002 */
@Composable
private fun rememberCallClock(state: VoiceCallState): String {
    val last = remember { mutableStateOf("0:00") }
    val clock by produceState(last.value, (state as? VoiceCallState.Active)?.startedAt) {
        val startedAt = (state as? VoiceCallState.Active)?.startedAt ?: return@produceState
        while (true) {
            value = ChatCopy.clock(System.currentTimeMillis() - startedAt)
            last.value = value
            kotlinx.coroutines.delay(250)
        }
    }
    return clock
}

/** \u63a5\u901a\u65f6\u523b\u5728\u7ec8\u6001\u540e\u4e5f\u7559\u7740(\u5bf9\u8bdd\u6d41\u9876\u4e0a\u90a3\u884c\u300c\u5df2\u63a5\u901a · \u65f6\u95f4\u300d\u4e0d\u6d88\u5931)\u3002 */
@Composable
private fun rememberStartedAt(state: VoiceCallState): Long? {
    val kept = remember { mutableStateOf<Long?>(null) }
    (state as? VoiceCallState.Active)?.let { kept.value = it.startedAt }
    return kept.value
}

/** \u5168\u5c4f\u3001\u4e0d\u53ef\u70b9\u5916\u90e8\u6536\u8d77\u7684 Dialog;\u72b6\u6001\u680f/\u5bfc\u822a\u680f\u56fe\u6807\u8ddf\u968f\u6df1\u6d45\u8272\u3002 */
@Composable
private fun CallDialog(content: @Composable () -> Unit) {
    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        val dark = OrbitTheme.colors.isDark
        val bg = OrbitTheme.colors.bg
        val view = LocalView.current
        SideEffect {
            val window = view.dialogWindow() ?: return@SideEffect
            // \u6574\u9875\u4e0d\u900f\u660e,\u540e\u9762\u4e0d\u7528\u53d8\u6697:\u53bb\u6389\u53d8\u6697\u6807\u5fd7(\u53ea\u628a\u4eae\u5ea6\u8c03 0 \u4e0d\u591f,\u7cfb\u7edf\u89c1\u5230\u53d8\u6697\u7a97\u53e3\u5c31\u628a\u72b6\u6001\u680f\u56fe\u6807\u5f3a\u5236\u6210\u767d\u8272),
            // \u7cfb\u7edf\u680f\u5237\u6210\u9875\u9762\u5e95\u8272,\u4e0d\u518d\u9732\u51fa\u4e00\u6761\u53d8\u6697\u7684\u65e7\u754c\u9762
            window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
            @Suppress("DEPRECATION")
            window.statusBarColor = bg.toArgb()
            @Suppress("DEPRECATION")
            window.navigationBarColor = bg.toArgb()
            WindowCompat.getInsetsController(window, window.decorView).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
        content()
    }
}

/** \u5f80\u4e0a\u627e\u5230\u627f\u8f7d\u8fd9\u6bb5 Compose \u5185\u5bb9\u7684 Dialog \u7a97\u53e3;\u4e2d\u95f4\u53ef\u80fd\u9694\u7740\u51e0\u5c42\u5bb9\u5668,\u4e0d\u80fd\u53ea\u770b\u76f4\u63a5\u7236\u7ea7\u3002 */
private fun View.dialogWindow(): Window? {
    var p: ViewParent? = parent
    while (p != null) {
        if (p is DialogWindowProvider) return p.window
        p = p.parent
    }
    return null
}

/** \u9875\u9762\u9aa8\u67b6:App \u5e95\u8272 + \u9876\u680f(\u6536\u8d77\u3001[header] \u5c0f\u56fe\u3001\u6807\u9898\u3001\u72b6\u6001\u53e5)+ \u4e00\u9053\u7ec6\u7ebf,[content] \u6392\u5728\u4e0b\u9762\u3002 */
@Composable
private fun CallPage(
    onCollapse: () -> Unit,
    header: @Composable () -> Unit,
    status: String?,
    statusColor: Color,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = OrbitTheme.colors
    Column(Modifier.fillMaxSize().background(c.bg)) {
        Row(
            Modifier.fillMaxWidth().statusBarsPadding().height(OrbitSize.TopBar).padding(horizontal = OrbitSpace.S8),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(OrbitSize.IconButton).clip(CircleShape)
                    .clickable(onClickLabel = stringResource(R.string.voicecall_collapse), onClick = onCollapse)
                    .testTag("voicecall-collapse"),
                contentAlignment = Alignment.Center,
            ) {
                Icon(OrbitIcons.Chevron, stringResource(R.string.voicecall_collapse), Modifier.size(OrbitSize.Icon).graphicsLayer { rotationZ = 90f }, tint = c.ink2)
            }
            Box(Modifier.padding(start = OrbitSpace.S4).size(40.dp).background(c.fill, CircleShape), contentAlignment = Alignment.Center) { header() }
            Column(Modifier.weight(1f).padding(start = OrbitSpace.S12)) {
                Text(stringResource(R.string.voicecall_title), style = OrbitType.BodyStrong, color = c.ink, maxLines = 1)
                if (status != null) {
                    Row(Modifier.testTag("voicecall-status"), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(Modifier.size(7.dp).background(statusColor, CircleShape))
                        Text(
                            status, style = OrbitType.Caption,
                            color = if (statusColor == c.bad) c.bad else c.ink2,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(c.hair))
        Column(Modifier.weight(1f).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) { content() }
    }
}

/** \u5bf9\u8bdd\u6d41:\u63a5\u901a\u884c + \u6c14\u6ce1 + \u6b65\u9aa4\u5361;\u51fa\u9519\u5361\u4e0e\u7ed3\u675f\u884c\u6302\u5728\u6700\u540e\u3002\u65b0\u5185\u5bb9\u8fdb\u6765\u81ea\u52a8\u6eda\u5230\u5e95\u3002 */
@Composable
private fun CallFeed(
    items: List<VoiceCallFeedItem>,
    startedAt: Long?,
    failedText: String?,
    endedText: String?,
    onRetry: () -> Unit,
    screens: Set<String> = emptySet(),
    onOpenTask: (VoiceCallFeedItem.Task) -> Unit = {},
    onWatch: (String) -> Unit = {},
    /** \u9875\u9876\u90a3\u884c\u300c\u4e0a\u6b21\u901a\u8bdd · 9:20 ›\u300d\u7684\u5b57\u548c\u70b9\u4e86\u505a\u4ec0\u4e48;\u8fd9\u4e2a\u5bf9\u8bdd\u6ca1\u6253\u8fc7\u522b\u7684\u901a\u8bdd\u4e3a null\u3002 */
    lastCall: Pair<String, () -> Unit>? = null,
) {
    val list = rememberLazyListState()
    val lastText = (items.lastOrNull() as? VoiceCallFeedItem.Said)?.text
    LaunchedEffect(items.size, lastText, failedText, endedText) {
        val count = list.layoutInfo.totalItemsCount
        if (count > 0) list.animateScrollToItem(count - 1)
    }
    val context = LocalContext.current
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val bubbleMax = maxWidth * 0.8f
        LazyColumn(
            Modifier.fillMaxSize().testTag("voicecall-feed"),
            state = list,
            contentPadding = PaddingValues(horizontal = OrbitSpace.Page, vertical = OrbitSpace.S12),
            verticalArrangement = Arrangement.spacedBy(OrbitSpace.S8),
        ) {
            // \u53ea\u8fd9\u4e00\u901a:\u300c\u5df2\u63a5\u901a\u300d\u90a3\u884c\u5f80\u4e0b;\u4e4b\u524d\u7684\u5728\u804a\u5929\u9875\u548c\u300c\u901a\u8bdd\u8bb0\u5f55\u300d\u91cc
            if (lastCall != null) item("last-call") { LastCallLink(lastCall.first, lastCall.second) }
            if (startedAt != null) item("connected") {
                SystemPill(stringResource(R.string.voicecall_connected_at, DateFormat.getTimeFormat(context).format(startedAt)))
            }
            items(items, key = { it.id }) { item ->
                when (item) {
                    is VoiceCallFeedItem.Said -> SaidBubble(item, bubbleMax)
                    is VoiceCallFeedItem.Task -> TaskCard(item, hasScreen = item.running && item.taskId in screens, onOpen = { onOpenTask(item) }, onWatch = { onWatch(item.taskId) })
                }
            }
            if (failedText != null) item("failed") { FailedCard(failedText, onRetry) }
            if (endedText != null) item("ended") { SystemPill(endedText) }
        }
    }
}

/** \u9875\u9876\u4e00\u884c\u6d45\u8272\u5c0f\u5b57\u300c\u4e0a\u6b21\u901a\u8bdd · 9:20 ›\u300d,\u70b9\u4e86\u5230\u804a\u5929\u91cc\u90a3\u4e00\u6bb5\u3002 */
@Composable
private fun LastCallLink(text: String, onClick: () -> Unit) {
    val c = OrbitTheme.colors
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Text(
            "$text ›",
            Modifier.clip(OrbitShapes.Chip).clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = 10.dp, vertical = 4.dp).testTag("voicecall-last-call"),
            style = OrbitType.Hint, color = c.accent,
        )
    }
}

@Composable
private fun SystemPill(text: String) {
    val c = OrbitTheme.colors
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Text(
            text, Modifier.background(c.fill, OrbitShapes.Chip).padding(horizontal = 10.dp, vertical = 4.dp),
            style = OrbitType.Hint, color = c.ink3,
        )
    }
}

/** \u4e00\u53e5\u8bdd\u7684\u6c14\u6ce1:\u4f60\u8bf4\u7684\u9760\u53f3\u6de1\u5f3a\u8c03\u8272\u5e95(\u540c\u804a\u5929\u91cc\u4f60\u7684\u6c14\u6ce1),Orbit \u8bf4\u7684\u9760\u5de6\u5361\u7247\u5e95;\u8bf4\u5230\u4e00\u534a\u7684\u534a\u900f\u660e\u3002 */
@Composable
private fun SaidBubble(item: VoiceCallFeedItem.Said, max: androidx.compose.ui.unit.Dp) {
    val c = OrbitTheme.colors
    val mine = item.speaker == VoiceCallFeedItem.Speaker.User
    Box(Modifier.fillMaxWidth(), contentAlignment = if (mine) Alignment.CenterEnd else Alignment.CenterStart) {
        val shape = if (mine) OrbitShapes.UserBubble else OrbitShapes.AnswerBubble
        val base = Modifier.widthIn(max = max).alpha(if (item.partial) PARTIAL_ALPHA else 1f).animateContentSize()
        if (mine) {
            // \u4f60\u8bf4\u7684/\u6253\u7684\u7167\u539f\u6837\u663e\u793a
            Text(
                if (item.partial) item.text + "…" else item.text,
                base.background(c.accent.copy(alpha = 0.14f), shape).padding(horizontal = 14.dp, vertical = 10.dp).testTag("voicecall-said-user"),
                style = OrbitType.Body, color = c.ink,
            )
        } else {
            // Orbit \u7684\u56de\u7b54\u53ef\u80fd\u5e26 Markdown(\u6253\u5b57\u8bf7\u6c42\u7684\u7ed3\u679c\u5c31\u662f\u4efb\u52a1\u7684\u4e66\u9762\u7b54\u590d),\u548c\u804a\u5929\u91cc\u4e00\u6837\u6e32\u67d3,\u522b\u9732\u51fa\u661f\u53f7
            MarkdownText(
                item.text, OrbitType.Body.copy(color = c.ink),
                base.background(c.surface, shape).border(1.dp, c.hair, shape).padding(horizontal = 14.dp, vertical = 10.dp).testTag("voicecall-said-orbit"),
                streaming = item.partial,
            )
        }
    }
}

/**
 * \u524d\u53f0\u6d3e\u51fa\u7684\u4e00\u4ef6\u4efb\u52a1:\u6807\u9898\u548c\u6b64\u523b\u7684\u9636\u6bb5,\u524d\u9762\u7684\u6b65\u9aa4\u90fd\u6253\u52fe,\u6700\u540e\u4e00\u6b65\u5728\u529e\u65f6\u8f6c\u5708\u3001\u529e\u5b8c\u65f6\u6253\u52fe\u3002
 * \u6b65\u9aa4\u591a\u4e86\u53ea\u9732\u6700\u65b0 [VISIBLE_STEPS] \u6761,\u66f4\u65e9\u7684\u5728\u5361\u7247\u91cc\u5f80\u4e0a\u6ed1\u770b,\u6709\u65b0\u8fdb\u5c55\u81ea\u52a8\u6eda\u56de\u6700\u5e95\u3002
 * \u70b9\u4e00\u4e0b\u8fdb\u8fd9\u4ef6\u4efb\u52a1\u7684\u300c\u8fd0\u884c\u8fc7\u7a0b\u300d(\u901a\u8bdd\u6536\u6210\u5c0f\u7403\u63a5\u7740\u901a);\u5728\u529e\u800c\u4e14\u6709\u753b\u9762\u65f6\u591a\u4e00\u4e2a\u300c\u770b\u753b\u9762\u300d,\u70b9\u4e86\u753b\u9762\u51fa\u73b0\u5728\u901a\u8bdd\u9875\u4e0a\u3002
 */
@Composable
private fun TaskCard(item: VoiceCallFeedItem.Task, hasScreen: Boolean, onOpen: () -> Unit, onWatch: () -> Unit) {
    val c = OrbitTheme.colors
    Column(
        Modifier.fillMaxWidth().clip(OrbitShapes.Card)
            .background(c.surface, OrbitShapes.Card).border(1.dp, c.hair, OrbitShapes.Card)
            .clickable(role = Role.Button, onClickLabel = stringResource(R.string.voicecall_task_open), onClick = onOpen)
            .padding(horizontal = 14.dp, vertical = 12.dp).animateContentSize().testTag("voicecall-task"),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    item.title, style = OrbitType.Label, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Text(
                    stringResource(phaseText(item.phase)), style = OrbitType.Label, color = c.ink2,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
            if (hasScreen) {
                Row(
                    Modifier.padding(start = 8.dp).clip(OrbitShapes.Chip).background(c.accent.copy(alpha = 0.12f), OrbitShapes.Chip)
                        .clickable(role = Role.Button, onClick = onWatch)
                        .padding(horizontal = 8.dp, vertical = 3.dp).testTag("voicecall-task-screen"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(OrbitIcons.Screens, null, Modifier.size(13.dp), tint = c.accent)
                    Text(stringResource(R.string.voicecall_task_screen), Modifier.padding(start = 4.dp), style = OrbitType.Hint, color = c.accent)
                }
            }
            Icon(OrbitIcons.Chevron, null, Modifier.padding(start = 6.dp).size(14.dp), tint = c.ink3)
        }
        TaskSteps(item)
    }
}

/** \u5361\u7247\u91cc\u7684\u6b65\u9aa4:\u8d85\u8fc7 [VISIBLE_STEPS] \u6761\u65f6\u7a97\u53e3\u53ea\u6709\u6700\u65b0\u51e0\u6761\u90a3\u4e48\u9ad8,\u91cc\u9762\u80fd\u6ed1;\u65b0\u8fdb\u5c55\u6765\u4e86\u6eda\u5230\u6700\u5e95\u3002 */
@Composable
private fun TaskSteps(item: VoiceCallFeedItem.Task) {
    val c = OrbitTheme.colors
    val steps = item.steps
    if (steps.isEmpty()) return
    val scroll = rememberScrollState()
    val heights = remember(item.taskId) { mutableStateMapOf<Int, Int>() }
    val density = LocalDensity.current
    val windowed = steps.size > VISIBLE_STEPS
    val window = if (windowed) {
        val tail = (steps.size - VISIBLE_STEPS until steps.size).map { heights[it] }
        if (tail.all { it != null }) with(density) { tail.sumOf { it ?: 0 }.toDp() } else null
    } else null
    LaunchedEffect(steps.size, scroll.maxValue) { scroll.scrollTo(scroll.maxValue) }
    Column(
        (if (windowed) Modifier.then(if (window != null) Modifier.height(window) else Modifier.heightIn(max = STEPS_WINDOW_FALLBACK)).verticalScroll(scroll) else Modifier)
            .fillMaxWidth().testTag("voicecall-task-steps"),
    ) {
        steps.forEachIndexed { index, step ->
            val running = item.running && index == steps.lastIndex
            Row(Modifier.onSizeChanged { heights[index] = it.height }.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(18.dp), contentAlignment = Alignment.Center) {
                    if (running) {
                        CircularProgressIndicator(Modifier.size(14.dp), color = c.accent, strokeWidth = 2.dp)
                    } else {
                        Box(Modifier.size(16.dp).background(c.okSoft, CircleShape), contentAlignment = Alignment.Center) {
                            Icon(OrbitIcons.Check, null, Modifier.size(11.dp), tint = c.ok)
                        }
                    }
                }
                // \u6b65\u9aa4\u884c\u53ef\u80fd\u662f\u4efb\u52a1\u7b54\u590d\u7684\u5f00\u5934,\u5e26 Markdown;\u4e00\u884c\u5c0f\u5b57\u91cc\u4e0d\u6392\u7248,\u53bb\u6389\u7b26\u53f7\u3001\u5e76\u6210\u4e00\u884c
                val plain = remember(step) { MarkdownModel.toPlainText(step).replace(LINE_BREAKS, " ") }
                Text(
                    plain, Modifier.padding(start = 10.dp), style = OrbitType.Body,
                    color = if (running) c.ink else c.ink2, maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun FailedCard(text: String, onRetry: () -> Unit) {
    val c = OrbitTheme.colors
    Row(
        Modifier.fillMaxWidth().background(c.badSoft, OrbitShapes.Card).padding(start = 14.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, Modifier.weight(1f), style = OrbitType.Body, color = c.bad)
        Box(
            Modifier.clip(OrbitShapes.Button).background(c.bad).clickable(onClick = onRetry)
                .padding(horizontal = 16.dp, vertical = 8.dp).testTag("voicecall-retry"),
        ) {
            Text(stringResource(R.string.voicecall_retry), style = OrbitType.Label, color = Color.White)
        }
    }
}

/**
 * \u5e95\u90e8\u63a7\u5236\u53f0:\u58f0\u6ce2\u6761(\u4f60\u8bf4\u8bdd\u662f\u5f3a\u8c03\u8272,Orbit \u8bf4\u8bdd\u662f\u6b21\u7ea7\u58a8\u8272,\u9759\u97f3\u65f6\u5e73\u8eba)\u3001\u53ef\u5c55\u5f00\u7684\u6253\u5b57\u884c,
 * \u4e00\u6392\u6309\u94ae:\u9759\u97f3\u3001\u6253\u5b57\u3001\u6302\u65ad(\u5e26\u8ba1\u65f6)\u3001\u514d\u63d0\u3002\u6ca1\u63a5\u901a\u524d\u9759\u97f3\u4e0e\u6253\u5b57\u4e0d\u53ef\u7528\u3002
 */
@Composable
private fun CallDock(
    active: Boolean,
    muted: Boolean,
    speakerOn: Boolean,
    level: Float,
    orbitSpeaking: Boolean,
    clock: String,
    onMute: () -> Unit,
    onSpeaker: () -> Unit,
    onSend: (String) -> Unit,
    onHangup: () -> Unit,
) {
    val c = OrbitTheme.colors
    var typing by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxWidth().navigationBarsPadding().imePadding()
            .padding(horizontal = OrbitSpace.S12, vertical = OrbitSpace.S8)
            .background(c.surface, OrbitShapes.Sheet).border(1.dp, c.hair, OrbitShapes.Sheet)
            .padding(OrbitSpace.S12),
    ) {
        LevelBars(level, color = if (orbitSpeaking) c.ink2 else if (muted) c.ink3 else c.accent, Modifier.fillMaxWidth().height(30.dp))
        if (typing && active) TypeLine(onSend, Modifier.padding(top = OrbitSpace.S8))
        Row(Modifier.fillMaxWidth().padding(top = OrbitSpace.S8), verticalAlignment = Alignment.CenterVertically) {
            RoundToggle(
                if (muted) OrbitIcons.MicOff else OrbitIcons.Mic,
                stringResource(if (muted) R.string.voicecall_unmute else R.string.voicecall_mute),
                on = muted, enabled = active, tag = "voicecall-mute", onClick = onMute,
            )
            Spacer(Modifier.size(OrbitSpace.S8))
            RoundToggle(
                OrbitIcons.Keyboard, stringResource(R.string.voicecall_keyboard),
                on = typing && active, enabled = active, tag = "voicecall-keyboard",
            ) { typing = !typing }
            Spacer(Modifier.weight(1f))
            Row(
                Modifier.height(48.dp).clip(CircleShape).background(c.bad)
                    .clickable(onClickLabel = stringResource(R.string.voicecall_hangup), onClick = onHangup)
                    .padding(horizontal = 20.dp).testTag("voicecall-hangup"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(OrbitIcons.HangUp, stringResource(R.string.voicecall_hangup), Modifier.size(22.dp), tint = Color.White)
                Text(clock, Modifier.padding(start = 6.dp).testTag("voicecall-clock"), style = OrbitType.BodyStrong, color = Color.White)
            }
            Spacer(Modifier.weight(1f))
            Spacer(Modifier.size(48.dp + OrbitSpace.S8))
            RoundToggle(OrbitIcons.Sound, stringResource(R.string.voicecall_speaker), on = speakerOn, enabled = true, tag = "voicecall-speaker", onClick = onSpeaker)
        }
    }
}

/** \u5706\u5f62\u5f00\u5173\u6309\u94ae:\u5e73\u65f6\u6de1\u5e95\u58a8\u8272\u56fe\u6807,\u6253\u5f00\u65f6\u53cd\u8272(\u58a8\u8272\u5e95\u3001\u5e95\u8272\u56fe\u6807)\u3002 */
@Composable
private fun RoundToggle(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    on: Boolean,
    enabled: Boolean,
    tag: String,
    onClick: () -> Unit,
) {
    val c = OrbitTheme.colors
    Box(
        Modifier.size(48.dp).alpha(if (enabled) 1f else 0.4f).clip(CircleShape)
            .background(if (on) c.ink else c.fill)
            .clickable(enabled = enabled, onClickLabel = label, onClick = onClick)
            .testTag(tag),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, label, Modifier.size(OrbitSize.Icon), tint = if (on) c.bg else c.ink)
    }
}

/** \u6253\u5b57\u884c:\u6253\u5b57\u4e0e\u8bf4\u8bdd\u540c\u8def,\u53d1\u51fa\u53bb\u548c\u8bf4\u7684\u4e00\u6837\u8fdb\u5bf9\u8bdd\u6d41\u3002 */
@Composable
private fun TypeLine(onSend: (String) -> Unit, modifier: Modifier = Modifier) {
    val c = OrbitTheme.colors
    var text by remember { mutableStateOf("") }
    Row(
        modifier.fillMaxWidth().background(c.fill, OrbitShapes.Composer).padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f)) {
            if (text.isEmpty()) Text(stringResource(R.string.voicecall_input_hint), style = OrbitType.Body, color = c.ink3, maxLines = 1)
            BasicTextField(
                text, { text = it }, Modifier.fillMaxWidth().testTag("voicecall-input"),
                textStyle = OrbitType.Body.copy(color = c.ink), cursorBrush = SolidColor(c.accent), maxLines = 3,
            )
        }
        val canSend = text.isNotBlank()
        Box(
            Modifier.size(34.dp).clip(CircleShape).background(if (canSend) c.accent else Color.Transparent)
                .clickable(enabled = canSend, onClickLabel = stringResource(R.string.chat_send)) {
                    onSend(text)
                    text = ""
                }
                .testTag("voicecall-send"),
            contentAlignment = Alignment.Center,
        ) {
            Icon(OrbitIcons.Up, stringResource(R.string.chat_send), Modifier.size(18.dp), tint = if (canSend) c.onAccent else c.ink3)
        }
    }
}

/** \u58f0\u6ce2\u6761:\u4e00\u6392\u7ad6\u6761,\u4e2d\u95f4\u9ad8\u4e24\u8fb9\u4f4e,\u9ad8\u5ea6\u968f [level] \u8d77\u4f0f;\u7cfb\u7edf\u5173\u52a8\u753b\u65f6\u53ea\u968f\u7535\u5e73\u53d8,\u4e0d\u81ea\u5df1\u6446\u3002 */
@Composable
private fun LevelBars(level: Float, color: Color, modifier: Modifier = Modifier) {
    val reduceMotion = OrbitTheme.reduceMotion
    var timeNanos by remember { mutableLongStateOf(0L) }
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner, reduceMotion) {
        if (reduceMotion) return@LaunchedEffect
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) withFrameNanos { timeNanos = it }
        }
    }
    val smooth = remember { floatArrayOf(0f) }
    Canvas(modifier) {
        smooth[0] += (level - smooth[0]) * 0.3f
        val t = timeNanos / 1e9f
        val bars = BAR_COUNT
        val barW = 3.dp.toPx()
        val gap = 3.dp.toPx()
        val total = bars * barW + (bars - 1) * gap
        val startX = (size.width - total) / 2f
        val minH = 4.dp.toPx()
        for (i in 0 until bars) {
            val centerFall = 1f - abs(i - (bars - 1) / 2f) / (bars / 1.6f)
            val wobble = if (reduceMotion) 1f else 0.45f + 0.55f * abs(sin(i * 1.7f + t * 9f))
            val h = (minH + smooth[0] * 2.2f * centerFall * wobble * size.height).coerceIn(minH, size.height)
            drawRoundRect(
                color, Offset(startX + i * (barW + gap), (size.height - h) / 2f), Size(barW, h),
                cornerRadius = CornerRadius(barW / 2f),
            )
        }
    }
}

private const val BAR_COUNT = 28
private val LINE_BREAKS = Regex("\\s*\\n+\\s*")

@Composable
private fun PillButton(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val c = OrbitTheme.colors
    Box(
        modifier.clip(OrbitShapes.Button).background(c.accent).clickable(onClick = onClick)
            .padding(horizontal = 28.dp, vertical = 12.dp),
    ) {
        Text(label, style = OrbitType.BodyStrong, color = c.onAccent)
    }
}

/**
 * \u8fdb\u901a\u8bdd\u524d\u7684\u95e8:\u6ca1\u6743\u9650\u3001\u6743\u9650\u88ab\u62d2\u8fc7\u3001\u6ca1\u914d\u51ed\u636e\u3001\u914d\u7f6e\u7684\u534f\u8bae\u4e0d\u652f\u6301\u901a\u8bdd,\u5404\u5360\u4e00\u9875;
 * \u90fd\u5728\u9875\u5185\u7ed9\u6309\u94ae,\u4e0d\u81ea\u52a8\u5f39\u7cfb\u7edf\u6846\u3002
 */
enum class VoiceCallGateStage { NeedPermission, PermissionDenied, NeedCredentials, UnsupportedProtocol, NeedListenSpeak }

/**
 * \u95e8\u7981\u9875:\u548c\u901a\u8bdd\u9875\u540c\u4e00\u4e2a\u9aa8\u67b6(App \u5e95\u8272\u3001\u540c\u4e00\u9876\u680f),\u4e2d\u95f4\u4e00\u9897\u5b89\u9759\u7684\u7403 + \u8bf4\u660e + \u4e3b\u6309\u94ae\u3002
 * [stage] \u51b3\u5b9a\u6587\u6848\u4e0e\u4e3b\u6309\u94ae:\u8bf7\u6c42\u6743\u9650 / \u53bb\u8bbe\u7f6e / \u53bb\u914d\u7f6e\u3002
 */
@Composable
fun VoiceCallGate(
    stage: VoiceCallGateStage,
    onRequestPermission: () -> Unit,
    onOpenSettings: () -> Unit,
    onGoConfigure: () -> Unit,
    onCollapse: () -> Unit,
) {
    CallDialog {
        val c = OrbitTheme.colors
        val ballColors = ballColors(c, failed = false)
        CallPage(
            onCollapse = onCollapse,
            header = { VoiceCallBall(VoiceCallShape.Globe, 0f, Modifier.size(34.dp), dotCount = 110, dotRadius = 0.055f, near = ballColors.first, far = ballColors.second) },
            status = null,
            statusColor = c.ink3,
        ) {
            val title: String
            val body: String
            val action: String
            val go: () -> Unit
            when (stage) {
                VoiceCallGateStage.NeedPermission -> {
                    title = stringResource(R.string.voicecall_mic_needed_title)
                    body = stringResource(R.string.voicecall_mic_needed_body)
                    action = stringResource(R.string.voicecall_mic_allow)
                    go = onRequestPermission
                }
                VoiceCallGateStage.PermissionDenied -> {
                    title = stringResource(R.string.voicecall_mic_needed_title)
                    body = stringResource(R.string.voicecall_mic_denied_body)
                    action = stringResource(R.string.voice_permission_open)
                    go = onOpenSettings
                }
                VoiceCallGateStage.NeedCredentials -> {
                    title = stringResource(R.string.voicecall_setup_title)
                    body = stringResource(R.string.voicecall_setup_body)
                    action = stringResource(R.string.voicecall_go_setup)
                    go = onGoConfigure
                }
                VoiceCallGateStage.NeedListenSpeak -> {
                    title = stringResource(R.string.voicecall_standard_title)
                    body = stringResource(R.string.voicecall_standard_body)
                    action = stringResource(R.string.voicecall_go_setup)
                    go = onGoConfigure
                }
                VoiceCallGateStage.UnsupportedProtocol -> {
                    title = stringResource(R.string.voicecall_protocol_title)
                    body = stringResource(R.string.voicecall_protocol_body)
                    action = stringResource(R.string.voicecall_go_setup)
                    go = onGoConfigure
                }
            }
            Column(
                Modifier.weight(1f).fillMaxWidth().navigationBarsPadding().padding(horizontal = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                VoiceCallBall(VoiceCallShape.Globe, 0f, Modifier.size(160.dp).alpha(0.7f), near = ballColors.first, far = ballColors.second)
                Text(title, Modifier.padding(top = OrbitSpace.S24), style = OrbitType.Title, color = c.ink, textAlign = TextAlign.Center)
                Text(body, Modifier.padding(top = 10.dp), style = OrbitType.Body, color = c.ink2, textAlign = TextAlign.Center)
                PillButton(action, Modifier.padding(top = OrbitSpace.S20).testTag("voicecall-gate-action"), go)
            }
        }
    }
}

/** \u4efb\u52a1\u5361\u4e0a\u9636\u6bb5\u90a3\u51e0\u4e2a\u5b57\u3002 */
private fun phaseText(phase: DeskTaskPhase): Int = when (phase) {
    DeskTaskPhase.Running, DeskTaskPhase.Queued -> R.string.voicecall_task_running
    DeskTaskPhase.NeedsYou -> R.string.voicecall_see_task_page
    DeskTaskPhase.Done -> R.string.voicecall_task_done
    DeskTaskPhase.Failed -> R.string.voicecall_task_failed
    DeskTaskPhase.Cancelled -> R.string.voicecall_task_cancelled
}

/** \u6253\u5f00\u901a\u8bdd\u524d\u5c31\u6709\u7684\u5185\u5bb9(\u548c\u8bf4\u5230\u4e00\u534a\u7684\u8bdd)\u753b\u6de1\u4e00\u70b9,\u548c\u8fd9\u901a\u7535\u8bdd\u91cc\u8bf4\u7684\u5206\u5f00\u3002 */
private const val PARTIAL_ALPHA = 0.6f

/** \u4efb\u52a1\u5361\u4e0a\u5e73\u65f6\u9732\u51fa\u7684\u6b65\u9aa4\u6761\u6570\u3002 */
private const val VISIBLE_STEPS = 2

/** \u8fd8\u6ca1\u91cf\u51fa\u6700\u65b0\u51e0\u6b65\u591a\u9ad8\u65f6,\u6b65\u9aa4\u7a97\u53e3\u5148\u6309\u8fd9\u4e2a\u9ad8\u5ea6\u3002 */
private val STEPS_WINDOW_FALLBACK = 64.dp

/** \u770b\u7740\u7684\u90a3\u4ef6\u4efb\u52a1\u6ca1\u753b\u9762\u4e86(\u529e\u5b8c\u3001\u5c4f\u91ca\u653e),\u9762\u677f\u505c\u5728\u6700\u540e\u4e00\u5e27\u8fd9\u4e48\u4e45\u518d\u6536\u8d77\u3002 */
private const val SCREEN_LINGER_MS = 2_000L

/**
 * \u901a\u8bdd\u9875\u4e0a\u65b9\u7684\u865a\u62df\u5c4f\u9762\u677f:\u7528\u6237\u5728\u4efb\u52a1\u5361\u4e0a\u70b9\u4e86\u300c\u770b\u753b\u9762\u300d\u624d\u51fa\u73b0,\u53ea\u770b\u4e0d\u70b9;
 * \u6807\u9898\u662f\u90a3\u4ef6\u4efb\u52a1,× \u5173\u6389\u3002\u90a3\u4ef6\u4efb\u52a1\u6ca1\u753b\u9762\u4e86,\u505c\u5728\u6700\u540e\u4e00\u5e27 [SCREEN_LINGER_MS] \u540e\u81ea\u5df1\u6536\u8d77\u3002
 */
@Composable
private fun WatchedScreen(call: VoiceCallHolder, items: List<VoiceCallFeedItem>, screens: Set<String>) {
    val watching = call.watching ?: return
    val source = remember(watching) { call.frames(watching) }
    val live = watching in screens && source != null
    LaunchedEffect(watching, live) {
        if (!live) {
            if (source != null) delay(SCREEN_LINGER_MS)
            if (call.watching == watching) call.watching = null
        }
    }
    if (source == null) return
    val c = OrbitTheme.colors
    val title = items.filterIsInstance<VoiceCallFeedItem.Task>().firstOrNull { it.taskId == watching }?.title.orEmpty()
    val frames = remember(source) { source.filterNotNull().previewFrames(same = ::sameFrame) }
    val frame by frames.collectAsState(initial = null)
    Column(
        Modifier.fillMaxWidth().padding(start = OrbitSpace.Page, end = OrbitSpace.Page, top = OrbitSpace.S8)
            .clip(OrbitShapes.Card).background(c.surface, OrbitShapes.Card).border(1.dp, c.hair, OrbitShapes.Card)
            .testTag("voicecall-screen-panel"),
    ) {
        Row(Modifier.fillMaxWidth().padding(start = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(OrbitIcons.Screens, null, Modifier.size(14.dp), tint = c.accent)
            Text(
                title, Modifier.weight(1f).padding(start = 6.dp), style = OrbitType.Label, color = c.ink,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Box(
                Modifier.size(OrbitSize.IconButton).clip(CircleShape)
                    .clickable(onClickLabel = stringResource(R.string.voicecall_screen_close)) { call.watching = null }
                    .testTag("voicecall-screen-close"),
                contentAlignment = Alignment.Center,
            ) {
                Icon(OrbitIcons.Close, stringResource(R.string.voicecall_screen_close), Modifier.size(16.dp), tint = c.ink2)
            }
        }
        Box(
            Modifier.fillMaxWidth().height(SCREEN_PANEL_HEIGHT).padding(start = 8.dp, end = 8.dp, bottom = 8.dp)
                .clip(OrbitShapes.Tile).background(c.fill),
            contentAlignment = Alignment.Center,
        ) {
            val bmp = frame
            if (bmp == null) {
                CircularProgressIndicator(Modifier.size(20.dp), color = c.accent, strokeWidth = 2.dp)
            } else {
                Image(bmp.asImageBitmap(), title, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            }
        }
    }
}

/** \u901a\u8bdd\u9875\u4e0a\u865a\u62df\u5c4f\u9762\u677f\u91cc\u753b\u9762\u7684\u9ad8\u5ea6\u3002 */
private val SCREEN_PANEL_HEIGHT = 260.dp
