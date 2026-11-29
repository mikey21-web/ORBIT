package com.orbit.assistant.voicecall.ui

import androidx.compose.ui.test.assertCountEquals
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.orbit.assistant.ChineseUi
import com.orbit.assistant.calls.CallRealtimeSession
import com.orbit.assistant.calls.VolcRealtimeEvent
import com.orbit.assistant.calls.VolcRealtimeException
import com.orbit.assistant.core.agent.TaskState
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.voicecall.EndReason
import com.orbit.assistant.voicecall.VoiceCallAudio
import com.orbit.assistant.voicecall.VoiceCallAudioRoute
import com.orbit.assistant.voicecall.VoiceCallError
import com.orbit.assistant.voicecall.VoiceCallFeed
import com.orbit.assistant.voicecall.VoiceCallSession
import com.orbit.assistant.voicecall.VoiceCallState
import com.orbit.assistant.voicecall.VoiceCallTranscript
import com.orbit.assistant.voicecall.ECHO_WINDOW_CAPACITY_CHARS
import com.orbit.assistant.voicecall.RingBuffer
import com.orbit.assistant.voicecall.VoiceCallRequest
import com.orbit.assistant.voicecall.VoiceDeskBridge
import com.orbit.assistant.voicecall.typedDeskResult
import com.orbit.assistant.core.frontdesk.DeskLedger
import com.orbit.assistant.core.frontdesk.DeskReport
import com.orbit.assistant.core.frontdesk.DeskSink
import com.orbit.assistant.core.frontdesk.DeskTaskPhase
import com.orbit.assistant.core.frontdesk.DeskTaskPort
import com.orbit.assistant.core.frontdesk.DeskToolExecutor
import com.orbit.assistant.core.frontdesk.DispatchOutcome
import com.orbit.assistant.core.frontdesk.FrontDesk
import com.orbit.assistant.core.frontdesk.ReportPolicy
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * \u901a\u8bdd\u9875\u5192\u70df:\u5047\u97f3\u9891 + \u5047\u5b9e\u65f6\u4f1a\u8bdd\u6ce8\u5165(\u53c2\u7167 VoiceHoldTest \u7684\u624b\u5199 fake \u6a21\u5f0f),\u4e0d\u7528\u771f\u9ea6\u514b\u98ce\u3001\u771f\u670d\u52a1\u3002
 * \u94fe:\u8fde\u63a5 → \u542c(\u7535\u6ce2\u5f62) → \u64ad\u97f3\u52a8\u753b → \u6253\u65ad → \u6302\u65ad → \u91cd\u8bd5 → \u4e0a\u9650;\u6743\u9650\u62d2\u7edd → \u53bb\u8bbe\u7f6e;\u7f3a\u51ed\u636e → \u53bb\u914d\u7f6e\u3002
 */
@RunWith(AndroidJUnit4::class)
class VoiceCallPageTest {

    @get:Rule(order = Int.MIN_VALUE) val chinese = ChineseUi()

    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private lateinit var scope: CoroutineScope

    @Before fun setUp() {
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    }

    @After fun tearDown() {
        scope.cancel()
    }

    /** \u5047\u97f3\u9891\u8bbe\u5907:\u5168\u7eff\u901a\u9053,\u91c7\u96c6\u5757\u7531\u6d4b\u8bd5\u5582,\u8bb0\u4e0b\u6253\u65ad/\u8d77\u505c\u6b21\u6570\u3002 */
    private class FakeAudio : VoiceCallAudio {
        override val micSilenced = MutableStateFlow(false)
        private val capture = Channel<ShortArray>(Channel.UNLIMITED)
        override val captureChunks: ReceiveChannel<ShortArray> get() = capture
        @Volatile override var onFocusLost: (() -> Unit)? = null
        @Volatile var interruptCount = 0
        @Volatile var focusAbandons = 0

        fun offerChunk(amplitude: Short = 500) {
            check(capture.trySend(ShortArray(320) { amplitude }).isSuccess)
        }

        override fun isTelephonyBusy() = false
        override fun requestCallAudio() = true
        override fun abandonCallAudio() { focusAbandons++ }
        override fun startCapture(inputSource: Int) = true
        override fun stopCapture() {}
        override fun startPlayback() = true
        override suspend fun writePlayback(pcm: ByteArray, byteCount: Int) {}
        override fun interruptPlayback() { interruptCount++ }
        override fun stopPlayback() {}
    }

    /** \u5047\u5b9e\u65f6\u4f1a\u8bdd:\u4e8b\u4ef6\u7531\u6d4b\u8bd5\u5582;\u8bb0\u4e0b\u5de5\u5177\u7ed3\u679c\u3002 */
    private class FakeRealtime : CallRealtimeSession {
        private val incoming = Channel<VolcRealtimeEvent>(Channel.UNLIMITED)
        override val events: Flow<VolcRealtimeEvent> = flow { for (event in incoming) emit(event) }
        val toolResults = mutableListOf<Pair<String, JsonObject>>()

        fun emit(event: VolcRealtimeEvent) { check(incoming.trySend(event).isSuccess) }
        override fun sendPcm16(bytes: ByteArray, byteCount: Int) = true
        override fun sendGreeting(text: String) = true
        override fun setMuted(muted: Boolean) = true
        override fun sendToolResult(callId: String, result: JsonObject): Boolean {
            toolResults += callId to result
            return true
        }
        override fun close() {}
    }

    /** \u5047\u540e\u53f0:\u7b2c N \u6b21\u6d3e\u5355\u5f00 tN,\u72b6\u6001\u53d6 [flows] \u91cc\u540c\u540d\u7684\u6d41;\u8bb0\u4e0b\u53d6\u6d88\u3002 */
    private class FakePort(private val flows: Map<String, MutableStateFlow<TaskState>>) : DeskTaskPort {
        private var count = 0
        val cancelled = mutableListOf<String>()
        @Synchronized
        override fun dispatch(words: String, note: String, parentConversation: String): DispatchOutcome =
            DispatchOutcome.Started("t${++count}")
        override fun state(taskId: String): StateFlow<TaskState>? = flows[taskId]
        override fun queuePosition(taskId: String): Int? = null
        override fun steer(taskId: String, words: String) = true
        override fun answer(taskId: String, words: String) = true
        override fun cancel(taskId: String): Boolean { cancelled += taskId; return true }
    }

    /**
     * \u4e00\u901a\u5047\u901a\u8bdd:\u771f session \u63a5\u5047\u8bbe\u5907;[connect] \u51b3\u5b9a\u8fde\u63a5\u6210\u8d25(\u53ef\u591a\u6b21,\u914d\u5408\u91cd\u8bd5)\u3002
     * \u524d\u53f0\u3001\u6865\u3001\u5bf9\u8bdd\u6d41\u6309\u751f\u4ea7\u88c5\u914d\u540c\u6837\u63a5(\u540e\u53f0\u6362\u6210 [FakePort])\u3002
     * \u4f1a\u8bdd\u4e00\u9020\u597d\u5c31\u5f00\u59cb\u8fde,\u8fd9\u65f6\u6d4b\u8bd5\u91cc\u7684\u53d8\u91cf\u8fd8\u6ca1\u8d4b\u4e0a:[connect] \u4ee5\u8fd9\u901a\u7535\u8bdd\u4e3a\u63a5\u6536\u8005,\u8fde\u81ea\u5df1\u7684 [rt] \u4e0d\u7ecf\u5916\u9762\u7684\u53d8\u91cf\u3002
     */
    private inner class Call(
        flows: Map<String, MutableStateFlow<TaskState>> = emptyMap(),
        connect: suspend Call.(Int) -> CallRealtimeSession,
        idleMs: Long? = 600_000L,
    ) {
        val audio = FakeAudio()
        val rt = FakeRealtime()
        val feed = VoiceCallFeed()
        val port = FakePort(flows)
        val transcript = VoiceCallTranscript(
            conversationId = { null },
            appendTurn = { _, _ -> },
        )
        private val ledger = DeskLedger()
        val desk = FrontDesk("conv-1", scope, port, ledger, ReportPolicy(System::currentTimeMillis), object : DeskSink {
            override suspend fun record(conversationId: String, report: DeskReport) {}
        })
        private val echoWindow = RingBuffer<String>(ECHO_WINDOW_CAPACITY_CHARS)
        private val gate = VoiceCallRequest(echoWindow)
        private val executor = DeskToolExecutor(port, ledger, gate, System::currentTimeMillis, "conv-1") {
            desk.track(it.taskId, it.title)
        }
        private val bridge = VoiceDeskBridge(desk, executor, { rt }, { it.title }, echoWindow::append)
        val busy = desk.active.map { views -> views.any { it.state == DeskTaskPhase.Running || it.state == DeskTaskPhase.Queued } }
            .stateIn(scope, SharingStarted.Eagerly, false)
        lateinit var session: VoiceCallSession

        init {
            session = VoiceCallSession(
                scope = scope,
                audio = audio,
                foregroundResumed = MutableStateFlow(true),
                connect = { attempt -> connect(attempt) },
                greeting = "\u4f60\u597d",
                echoWindow = echoWindow,
                requestGate = gate,
                onDeskCall = { callId, name, args -> scope.launch { bridge.onFunctionCall(callId, name, args) } },
                onTypedText = { text ->
                    scope.launch {
                        typedDeskResult(bridge.dispatchTyped(text)).let {
                            transcript.onAssistant(it)
                            feed.onAssistant(it, isFinal = true)
                        }
                        session.onLocalReply()
                    }
                },
                onUserTranscript = { text, isFinal ->
                    feed.onUser(text, isFinal)
                    if (isFinal) transcript.onUser(text)
                },
                onAssistantTranscript = { text, isFinal ->
                    feed.onAssistant(text, isFinal)
                    if (isFinal) transcript.onAssistant(text)
                },
                onAssistantDraft = feed::onAssistantDraft,
                idleMs = idleMs,
            )
            bridge.attach()
            scope.launch { desk.active.collect(feed::onTasks) }
        }
    }

    /**
     * \u5173\u6389\u52a8\u6548\u518d\u753b:\u70b9\u9635\u7403\u5f00\u7740\u52a8\u6548\u65f6\u6bcf\u4e00\u5e27\u90fd\u8981\u4e0b\u4e00\u5e27,\u754c\u9762\u6d4b\u8bd5\u6c38\u8fdc\u7b49\u4e0d\u5230\u7a7a\u95f2(ComposeNotIdle);
     * \u5173\u6389\u540e\u7403\u6309\u5f62\u6001\u548c\u7535\u5e73\u9759\u6b62\u5730\u753b,\u5f62\u6001\u7684 testTag \u4e0d\u53d8\u3002
     */
    @androidx.compose.runtime.Composable
    private fun StillTheme(content: @androidx.compose.runtime.Composable () -> Unit) = OrbitTheme(reduceMotion = true, content = content)

    private fun show(
        call: Call,
        onCollapse: () -> Unit = {},
        screens: StateFlow<Set<String>> = MutableStateFlow(emptySet()),
        frames: (String) -> StateFlow<android.graphics.Bitmap?>? = { null },
        onOpenTask: (String) -> Unit = {},
        calls: List<com.orbit.assistant.chat.ConversationCall> = emptyList(),
        onOpenRecord: (String) -> Unit = {},
    ) {
        val audioRoute = VoiceCallAudioRoute(InstrumentationRegistry.getInstrumentation().targetContext)
        val holder = VoiceCallHolder(call.session, call.busy, audioRoute, call.transcript, call.feed, screens, frames)
        compose.setContent {
            StillTheme {
                VoiceCallPage(holder, onCollapse, { onOpenTask(it.taskId) }, calls, onOpenRecord)
            }
        }
    }

    private fun awaitState(session: VoiceCallSession, timeoutMs: Long = 5_000, pred: (VoiceCallState) -> Boolean) {
        val deadline = SystemClock.uptimeMillis() + timeoutMs
        while (!pred(session.state.value) && SystemClock.uptimeMillis() < deadline) Thread.sleep(20)
        assertTrue("state is ${session.state.value}", pred(session.state.value))
    }

    private fun awaitValue(timeoutMs: Long = 5_000, pred: () -> Boolean) {
        val deadline = SystemClock.uptimeMillis() + timeoutMs
        while (!pred() && SystemClock.uptimeMillis() < deadline) Thread.sleep(20)
        assertTrue(pred())
    }

    /** \u7b49\u4e00\u4e2a\u6587\u672c\u8282\u70b9\u51fa\u73b0(\u5bf9\u8bdd\u6d41\u7ecf\u524d\u53f0→feed \u5f02\u6b65\u66f4\u65b0,\u76f4\u63a5\u65ad\u8a00\u53ef\u80fd\u8e29\u7a7a)\u3002 */
    private fun awaitText(text: String, timeoutMs: Long = 5_000) {
        compose.waitUntil(timeoutMs) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
    }

    /** \u7403\u7684\u5f62\u6001\u4ece testTag \u8bfb(\u70b9\u9635\u7403\u4e0d\u518d\u628a\u82f1\u6587\u679a\u4e3e\u540d\u8bfb\u7ed9 TalkBack)\u3002 */
    private fun ballMode(): String? {
        for (mode in listOf("Web", "Globe", "Wave", "Orbits")) {
            if (compose.onAllNodesWithTag("voicecall-ball-" + mode).fetchSemanticsNodes().isNotEmpty()) return mode
        }
        return null
    }

    private fun awaitBall(mode: String) {
        compose.waitUntil(5_000) { ballMode() == mode }
        assertEquals(mode, ballMode())
    }

    /** \u63a5\u901a:\u5582\u4e00\u5757\u5b89\u9759\u7684\u9996\u5757,\u7b49\u5230 Active\u3002 */
    private fun reachActive(call: Call) {
        call.audio.offerChunk(amplitude = 100)
        awaitState(call.session) { it is VoiceCallState.Active }
    }

    private fun pcm(sample: Short, bytes: Int): ByteArray {
        val out = ByteArray(bytes)
        for (i in 0 until bytes / 2) {
            out[2 * i] = (sample.toInt() and 0xFF).toByte()
            out[2 * i + 1] = (sample.toInt() shr 8 and 0xFF).toByte()
        }
        return out
    }

    // ---------- \u8fde\u63a5 → \u542c → \u64ad\u97f3\u52a8\u753b → \u6253\u65ad → \u6302\u65ad → \u91cd\u8bd5 → \u4e0a\u9650 ----------

    @Test fun connectingShowsStatusAndWebBallThenActiveShowsClockAndGlobe() {
        val gate = kotlinx.coroutines.CompletableDeferred<CallRealtimeSession>()
        val call = Call(connect = { gate.await() })
        show(call)
        // \u8fde\u63a5\u4e2d:\u72b6\u6001\u8bcd + Web \u5f62\u6001\u7403;\u8ba1\u65f6\u8fd8\u6ca1\u5f00\u59cb
        compose.onNodeWithText("\u6b63\u5728\u8fde\u63a5…").assertIsDisplayed()
        awaitBall("Web")

        // \u670d\u52a1\u63a5\u4e0a\u4e86:\u68c0\u67e5\u9ea6\u514b\u98ce → \u63a5\u901a
        gate.complete(call.rt)
        reachActive(call)
        compose.onNodeWithText("\u5728\u542c\u4f60\u8bf4").assertIsDisplayed()
        // \u8ba1\u65f6\u5728\u6302\u65ad\u94ae\u91cc,\u5e76\u8fdb\u4e86\u6309\u94ae\u7684\u8bed\u4e49,\u6309\u672a\u5408\u5e76\u7684\u6811\u627e
        compose.onNodeWithTag("voicecall-clock", useUnmergedTree = true).assertTextEquals("0:00")
        awaitBall("Globe")
        call.session.end(EndReason.Hangup)
    }

    @Test fun micLevelSwitchesBallToWave() {
        val call = Call(connect = { rt })
        show(call)
        reachActive(call)
        awaitBall("Globe")
        // \u7528\u6237\u5f00\u53e3:\u54cd\u4eae\u91c7\u96c6\u5757\u8fdb\u6765,\u7403\u6362\u6210 Wave
        repeat(3) { call.audio.offerChunk(amplitude = 4_000) }
        awaitBall("Wave")
        call.session.end(EndReason.Hangup)
    }

    @Test fun cloudAudioDrivesSpeakerLevelAndWave() {
        val call = Call(connect = { rt })
        show(call)
        reachActive(call)
        awaitBall("Globe")
        // \u52a9\u624b\u64ad\u97f3:\u4e91\u7aef\u97f3\u9891\u8fdb\u64ad\u653e\u961f\u5217,\u7535\u5e73\u8d77\u6765,\u7403\u6362\u6210 Wave
        call.rt.emit(VolcRealtimeEvent.Audio(pcm(4_000, 4_800)))
        awaitBall("Wave")
        call.session.end(EndReason.Hangup)
    }

    @Test fun workingTaskShowsTaskCardAndStatusLines() {
        // \u4efb\u52a1\u5361\u4e0a\u7684\u8fdb\u5ea6\u53d6\u4efb\u52a1\u7ed9\u4eba\u770b\u7684\u90a3\u53e5(narration),\u4e0d\u53d6\u6b65\u9aa4\u5907\u6ce8
        val flow = MutableStateFlow<TaskState>(TaskState.Running(1, "open_app", narration = "\u6b63\u5728\u6253\u5f00\u8bbe\u7f6e"))
        val call = Call(mapOf("t1" to flow), connect = { rt })
        show(call)
        reachActive(call)
        // \u6253\u5b57\u529e\u4e8b:\u5148\u70b9\u952e\u76d8\u5c55\u5f00\u8f93\u5165\u884c,\u53d1\u51fa\u53bb\u540e\u76f4\u63a5\u6d3e\u5355,\u4efb\u52a1\u5361\u4e0a\u6765
        compose.onNodeWithTag("voicecall-keyboard").performClick()
        compose.onNodeWithTag("voicecall-input").performTextInput("\u5e2e\u6211\u5f00\u6df1\u8272\u6a21\u5f0f")
        compose.onNodeWithTag("voicecall-send").performClick()
        awaitText("\u6b63\u5728\u6253\u5f00\u8bbe\u7f6e")
        // \u529e\u5b8c:\u5361\u7247\u6536\u5c3e\u6807\u300c\u5df2\u5b8c\u6210\u300d
        flow.value = TaskState.Succeeded("\u5f00\u597d\u4e86")
        awaitText("\u5df2\u5b8c\u6210")
        compose.onNodeWithTag("voicecall-input").assertTextEquals("")
        call.session.end(EndReason.Hangup)
    }

    @Test fun tappingATaskCardOpensItAndViewScreenShowsTheScreenOnTheCallPage() {
        val flow = MutableStateFlow<TaskState>(TaskState.Running(1, "open_app", narration = "\u6b63\u5728\u6253\u5f00\u8bbe\u7f6e"))
        val call = Call(mapOf("t1" to flow), connect = { rt })
        val screens = MutableStateFlow<Set<String>>(emptySet())
        val frame = MutableStateFlow<android.graphics.Bitmap?>(android.graphics.Bitmap.createBitmap(90, 160, android.graphics.Bitmap.Config.ARGB_8888))
        val opened = mutableListOf<String>()
        show(call, screens = screens, frames = { frame }, onOpenTask = { opened += it })
        reachActive(call)
        compose.onNodeWithTag("voicecall-keyboard").performClick()
        compose.onNodeWithTag("voicecall-input").performTextInput("\u5e2e\u6211\u5f00\u6df1\u8272\u6a21\u5f0f")
        compose.onNodeWithTag("voicecall-send").performClick()
        awaitText("\u6b63\u5728\u6253\u5f00\u8bbe\u7f6e")
        // \u8fd8\u6ca1\u5efa\u5c4f:\u6ca1\u6709\u300c\u770b\u753b\u9762\u300d;\u5efa\u4e86\u5c4f\u5c31\u51fa\u6765
        compose.onAllNodesWithTag("voicecall-task-screen").assertCountEquals(0)
        val taskId = call.feed.items.value.filterIsInstance<com.orbit.assistant.voicecall.VoiceCallFeedItem.Task>().single().taskId
        screens.value = setOf(taskId)
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("voicecall-task-screen").fetchSemanticsNodes().isNotEmpty() }
        // \u70b9\u300c\u770b\u753b\u9762\u300d:\u753b\u9762\u51fa\u73b0\u5728\u901a\u8bdd\u9875\u4e0a,\u4e0d\u79bb\u5f00\u901a\u8bdd;× \u5173\u6389
        compose.onNodeWithTag("voicecall-task-screen").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("voicecall-screen-panel").fetchSemanticsNodes().isNotEmpty() }
        assertTrue(opened.isEmpty())
        compose.onNodeWithTag("voicecall-screen-close").performClick()
        compose.onAllNodesWithTag("voicecall-screen-panel").assertCountEquals(0)
        // \u70b9\u5361\u7247:\u4ea4\u7ed9\u5bbf\u4e3b\u6253\u5f00\u90a3\u4ef6\u4efb\u52a1
        compose.onNodeWithTag("voicecall-task").performClick()
        assertEquals(listOf(taskId), opened)
        // \u529e\u5b8c\u4e86\u5c31\u4e0d\u518d\u663e\u793a\u300c\u770b\u753b\u9762\u300d
        flow.value = TaskState.Succeeded("\u5f00\u597d\u4e86")
        awaitText("\u5df2\u5b8c\u6210")
        compose.onAllNodesWithTag("voicecall-task-screen").assertCountEquals(0)
        call.session.end(EndReason.Hangup)
    }

    @Test fun bargeInInterruptsPlaybackButNeverCancelsTheRunningTask() {
        // \u4efb\u52a1\u5361\u4e0a\u7684\u8fdb\u5ea6\u53d6\u4efb\u52a1\u7ed9\u4eba\u770b\u7684\u90a3\u53e5(narration),\u4e0d\u53d6\u6b65\u9aa4\u5907\u6ce8
        val flow = MutableStateFlow<TaskState>(TaskState.Running(1, "open_app", narration = "\u6b63\u5728\u6253\u5f00\u8bbe\u7f6e"))
        val call = Call(mapOf("t1" to flow), connect = { rt })
        show(call)
        reachActive(call)
        compose.onNodeWithTag("voicecall-keyboard").performClick()
        compose.onNodeWithTag("voicecall-input").performTextInput("\u5e2e\u6211\u5f00\u6df1\u8272\u6a21\u5f0f")
        compose.onNodeWithTag("voicecall-send").performClick()
        awaitText("\u6b63\u5728\u6253\u5f00\u8bbe\u7f6e")
        // \u7528\u6237\u5f00\u53e3\u6253\u65ad:\u53ea\u505c\u64ad\u653e,\u540e\u53f0\u4efb\u52a1\u7167\u5e38\u8dd1
        call.rt.emit(VolcRealtimeEvent.UserSpeaking)
        awaitValue { call.audio.interruptCount == 1 }
        assertTrue(call.port.cancelled.isEmpty())
        assertTrue(flow.value is TaskState.Running)
        compose.onAllNodesWithText("\u6b63\u5728\u6253\u5f00\u8bbe\u7f6e").fetchSemanticsNodes().isNotEmpty().let(::assertTrue)
        call.session.end(EndReason.Hangup)
    }

    @Test fun hangupShowsEndedCopy() {
        val call = Call(connect = { rt })
        show(call)
        reachActive(call)
        compose.onNodeWithTag("voicecall-hangup").performClick()
        compose.onNodeWithText("\u901a\u8bdd\u5df2\u7ed3\u675f").assertIsDisplayed()
        assertTrue(call.session.state.value is VoiceCallState.Ended)
        assertEquals(1, call.audio.focusAbandons)
    }

    @Test fun failureShowsErrorCopyAndRetryRerunsTheFlow() {
        val attempts = AtomicInteger(0)
        val call = Call(connect = {
            if (attempts.incrementAndGet() == 1) throw VolcRealtimeException(VolcRealtimeException.Kind.TIMEOUT) else rt
        })
        show(call)
        // \u7b2c\u4e00\u6b21\u5931\u8d25:\u9519\u8bef\u6587\u6848(\u9876\u680f\u72b6\u6001 + \u9519\u8bef\u5361\u5404\u4e00\u6761) + \u5c31\u5730\u91cd\u8bd5
        awaitText("\u8fde\u63a5\u8d85\u65f6\uff0c\u518d\u8bd5\u4e00\u6b21")
        compose.onNodeWithTag("voicecall-retry").performClick()
        reachActive(call)
        compose.onNodeWithText("\u5728\u542c\u4f60\u8bf4").assertIsDisplayed()
        assertEquals(2, attempts.get())
        call.session.end(EndReason.Hangup)
    }

    @Test fun aQuietCallEndsWithItsOwnCopy() {
        val call = Call(connect = { rt }, idleMs = 300L)
        show(call)
        reachActive(call)
        awaitState(call.session) { it == VoiceCallState.Ended(EndReason.Idle, idleMinutes = 1) }
        compose.onNodeWithText("1 \u5206\u949f\u6ca1\u6709\u52a8\u9759\uff0c\u901a\u8bdd\u5df2\u7ed3\u675f", substring = true).assertIsDisplayed()
    }

    @Test fun collapseInvokesCallback() {
        val collapses = AtomicInteger(0)
        val call = Call(connect = { rt })
        show(call, onCollapse = { collapses.incrementAndGet() })
        reachActive(call)
        compose.onNodeWithTag("voicecall-collapse").performClick()
        assertEquals(1, collapses.get())
        call.session.end(EndReason.Hangup)
    }

    @Test fun theLastCallLinkJumpsToItAndThePageHasNoMenu() {
        val picked = mutableListOf<String>()
        val earlier = com.orbit.assistant.chat.ConversationCall("old", 1_000L, 61_000L, spoke = true)
        val call = Call(connect = { rt })
        show(call, calls = listOf(earlier), onOpenRecord = { picked += it })
        reachActive(call)
        compose.onNodeWithTag("voicecall-last-call").performClick()
        assertEquals(listOf("old"), picked)
        // \u901a\u8bdd\u8bb0\u5f55\u548c\u901a\u8bdd\u8bbe\u7f6e\u4ece\u804a\u5929\u9875\u53f3\u4e0a\u89d2\u7684 ⋯ \u8fdb,\u901a\u8bdd\u9875\u4e0d\u518d\u653e ⋯
        compose.onNodeWithTag("voicecall-more").assertDoesNotExist()
        call.session.end(EndReason.Hangup)
    }

    // ---------- \u6743\u9650 / \u51ed\u636e\u7684\u95e8 ----------

    @Test fun permissionGateRequestsThenPointsToSettings() {
        val requests = AtomicInteger(0)
        val settings = AtomicInteger(0)
        var stage by mutableStateOf(VoiceCallGateStage.NeedPermission)
        compose.setContent {
            StillTheme {
                VoiceCallGate(
                    stage,
                    onRequestPermission = { requests.incrementAndGet() },
                    onOpenSettings = { settings.incrementAndGet() },
                    onGoConfigure = {},
                    onCollapse = {},
                )
            }
        }
        compose.onNodeWithText("\u8bed\u97f3\u901a\u8bdd\u8981\u7528\u9ea6\u514b\u98ce").assertIsDisplayed()
        compose.onNodeWithText("\u5141\u8bb8\u9ea6\u514b\u98ce").performClick()
        assertEquals(1, requests.get())
        // \u7528\u6237\u62d2\u7edd\u8fc7:\u6539\u6307\u5230\u7cfb\u7edf\u8bbe\u7f6e
        stage = VoiceCallGateStage.PermissionDenied
        compose.onNodeWithText("\u53bb\u8bbe\u7f6e").performClick()
        assertEquals(1, settings.get())
    }

    @Test fun credentialsGatePointsToSetup() {
        val setups = AtomicInteger(0)
        compose.setContent {
            StillTheme {
                VoiceCallGate(
                    VoiceCallGateStage.NeedCredentials,
                    onRequestPermission = {},
                    onOpenSettings = {},
                    onGoConfigure = { setups.incrementAndGet() },
                    onCollapse = {},
                )
            }
        }
        compose.onNodeWithText("\u5148\u914d\u7f6e\u5b9e\u65f6\u8bed\u97f3").assertIsDisplayed()
        compose.onNodeWithText("\u53bb\u914d\u7f6e").performClick()
        assertEquals(1, setups.get())
    }

    @Test fun unsupportedProtocolGateExplainsAndPointsToSetup() {
        val setups = AtomicInteger(0)
        compose.setContent {
            StillTheme {
                VoiceCallGate(
                    VoiceCallGateStage.UnsupportedProtocol,
                    onRequestPermission = {},
                    onOpenSettings = {},
                    onGoConfigure = { setups.incrementAndGet() },
                    onCollapse = {},
                )
            }
        }
        compose.onNodeWithText("\u8bed\u97f3\u901a\u8bdd\u9700\u8981\u517c\u5bb9\u7684\u914d\u7f6e").assertIsDisplayed()
        compose.onNodeWithText("\u53bb\u914d\u7f6e").performClick()
        assertEquals(1, setups.get())
    }
}
