package com.orbit.assistant.voice.ui

import android.Manifest
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.orbit.assistant.ChineseUi
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.voice.SpeechEngineSpec
import com.orbit.assistant.voice.SpeechEvent
import com.orbit.assistant.voice.SpeechSession
import com.orbit.assistant.voice.VoiceSource
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import com.orbit.assistant.voice.SpeechFailure
import androidx.compose.ui.test.onNodeWithText
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import com.orbit.assistant.chat.ui.Composer
import com.orbit.assistant.chat.ui.ComposerMode

/** \u5bf9\u8bdd\u8f93\u5165\u680f\u6309\u4f4f\u8bf4\u8bdd:\u957f\u6309\u8f93\u5165\u6846\u6d6e\u8d77\u300c\u5728\u542c\u300d\u5361\u7247,\u677e\u5f00\u540e\u5b57\u63a5\u5728\u8f93\u5165\u6846\u91cc;\u4e0a\u6ed1\u53d6\u6d88\u65f6\u4ec0\u4e48\u90fd\u4e0d\u586b\u3002\u7528\u5047\u7684\u8bed\u97f3\u6765\u6e90,\u4e0d\u7528\u9ea6\u514b\u98ce\u3002 */
@RunWith(AndroidJUnit4::class)
class VoiceHoldTest {
    @get:Rule(order = Int.MIN_VALUE) val chinese = ChineseUi()

    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    /** \u5047\u4f1a\u8bdd:\u4e8b\u4ef6\u7531\u6d4b\u8bd5\u5582;\u8bb0\u4e0b\u677e\u5f00\u3001\u53d6\u6d88\u7684\u6b21\u6570\u3002 */
    private class FakeSession : SpeechSession {
        val out = Channel<SpeechEvent>(Channel.UNLIMITED)
        override val events: Flow<SpeechEvent> = out.receiveAsFlow()
        override val live = true
        @Volatile var released = 0
        @Volatile var cancelled = 0
        override fun release() { released++ }
        override fun cancel() { cancelled++; out.close() }
    }

    private class FakeVoice : VoiceSource {
        val sessions = mutableListOf<FakeSession>()
        override fun spec(): SpeechEngineSpec = SpeechEngineSpec.System(onDevice = true)
        override fun start(language: String?): SpeechSession = FakeSession().also { sessions += it }
    }

    /** \u5f15\u64ce\u4e0d\u53ef\u7528\u7684\u5047\u6765\u6e90(\u7cfb\u7edf\u8bc6\u522b\u6ca1\u54cd\u5e94);\u4e0d\u8be5\u6709\u4eba\u6765\u8d77\u4f1a\u8bdd\u3002 */
    private class UnavailableVoice : VoiceSource {
        override fun spec(): SpeechEngineSpec = SpeechEngineSpec.Unavailable(SpeechEngineSpec.Why.SystemNoResponse)
        override fun start(language: String?): SpeechSession = error("\u4e0d\u53ef\u7528\u7684\u5f15\u64ce\u4e0d\u8be5\u8d77\u4f1a\u8bdd")
    }

    private val voice = FakeVoice()

    @Before fun grantMic() {
        val inst = InstrumentationRegistry.getInstrumentation()
        inst.uiAutomation.grantRuntimePermission(inst.targetContext.packageName, Manifest.permission.RECORD_AUDIO)
    }

    /** \u300c\u677e\u5f00 \u53d1\u9001\u300d\u53d1\u51fa\u7684\u5b57;[composer] \u5e26\u4e0a sendVoice = true \u65f6\u624d\u6709\u8fd9\u6761\u8def\u3002 */
    private val voiceSent = mutableListOf<String>()

    private fun composer(text: String = "", sendVoice: Boolean = false, source: VoiceSource = voice) = compose.setContent {
        OrbitTheme {
            var t by remember { mutableStateOf(text) }
            Box(Modifier.fillMaxSize()) {
                Composer(
                    Modifier, t, { t = it }, ComposerMode.Idle, hasHistory = false, onSend = {}, onStop = {},
                    voice = source,
                    onVoiceText = { t = com.orbit.assistant.voice.HoldToTalk.join(t, it) },
                    onVoiceSend = if (sendVoice) ({ voiceSent += com.orbit.assistant.voice.HoldToTalk.join(t, it); t = "" }) else null,
                )
            }
        }
    }

    private fun waitTag(tag: String) = compose.waitUntil(5_000) { compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
    private fun waitNoTag(tag: String) = compose.waitUntil(5_000) { compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isEmpty() }

    /** \u6309\u5728\u8f93\u5165\u6846\u4e2d\u95f4\u7684\u624b\u6307\u8981\u5f80\u4e0a\u79fb\u591a\u5c11,\u624d\u5230\u300c\u5728\u542c\u300d\u5361\u7247\u91cc y = \u5361\u7247\u4e0a\u6cbf + [intoCard](\u8d1f\u6570\u662f\u5361\u7247\u4e0a\u6cbf\u4ee5\u4e0a)\u3002 */
    private fun liftTo(intoCard: Float): Float {
        val card = compose.onNodeWithTag("voice-listen").fetchSemanticsNode().boundsInRoot
        val field = compose.onNodeWithTag("composer-field").fetchSemanticsNode().boundsInRoot
        return (card.top + intoCard) - field.center.y
    }

    @Test fun holdShowsTheListenCardAndReleaseFillsTheField() {
        composer("\u5e2e\u6211")
        compose.onNodeWithTag("composer-field").performTouchInput { down(center) }
        waitTag("voice-listen")
        val session = voice.sessions.single()
        session.out.trySend(SpeechEvent.Partial("\u8ba2\u660e\u5929", "\u7684\u7968"))
        // \u6309\u6ee1\u534a\u79d2\u4ee5\u4e0a\u624d\u4e0d\u7b97\u8bef\u89e6
        Thread.sleep(700)
        compose.onNodeWithTag("composer-field").performTouchInput { up() }
        compose.waitUntil(5_000) { session.released == 1 }
        session.out.trySend(SpeechEvent.Final("\u8ba2\u660e\u5929\u7684\u7968"))
        session.out.close()
        waitNoTag("voice-listen")
        compose.onNodeWithTag("composer-field").assertTextEquals("\u5e2e\u6211\u8ba2\u660e\u5929\u7684\u7968")
    }

    @Test fun focusedFieldKeepsLongPressForTheSystem() {
        composer("\u5e2e\u6211\u8ba2\u7968")
        // \u70b9\u4e00\u4e0b:\u805a\u7126\u6253\u5b57
        compose.onNodeWithTag("composer-field").performClick()
        compose.onNodeWithTag("composer-field").assertIsFocused()
        // \u805a\u7126\u540e\u957f\u6309\u662f\u7cfb\u7edf\u7684\u9009\u5b57\u3001\u7c98\u8d34,\u4e0d\u5f00\u59cb\u542c
        compose.onNodeWithTag("composer-field").performTouchInput { down(center) }
        Thread.sleep(800)
        compose.waitForIdle()
        compose.onNodeWithTag("composer-field").performTouchInput { up() }
        compose.waitForIdle()
        assertEquals(0, voice.sessions.size)
        assertEquals(0, compose.onAllNodesWithTag("voice-listen").fetchSemanticsNodes().size)
    }

    @Test fun focusedMicButtonFillsTheField() {
        composer("\u5e2e\u6211")
        compose.onNodeWithTag("composer-field").performClick()
        compose.onNodeWithTag("composer-field").assertIsFocused()
        waitTag("composer-mic")
        compose.onNodeWithTag("composer-mic").performTouchInput { down(center) }
        waitTag("voice-listen")
        val session = voice.sessions.single()
        session.out.trySend(SpeechEvent.Partial("\u8ba2\u660e\u5929", "\u7684\u7968"))
        Thread.sleep(700)
        compose.onNodeWithTag("composer-mic").performTouchInput { up() }
        compose.waitUntil(5_000) { session.released == 1 }
        session.out.trySend(SpeechEvent.Final("\u8ba2\u660e\u5929\u7684\u7968"))
        session.out.close()
        waitNoTag("voice-listen")
        compose.onNodeWithTag("composer-field").assertTextEquals("\u5e2e\u6211\u8ba2\u660e\u5929\u7684\u7968")
    }

    /** \u5df2\u5141\u8bb8\u5f55\u97f3,\u8bc6\u522b\u670d\u52a1\u4ecd\u62a5\u5f55\u97f3\u51fa\u9519:\u5f39\u8bf4\u660e(\u9ea6\u514b\u98ce\u603b\u5f00\u5173\u3001\u6743\u9650\u7ba1\u7406);\u522b\u7684\u9ea6\u514b\u98ce\u8d77\u4e0d\u6765\u7167\u65e7\u53ea\u63d0\u793a\u4e00\u53e5\u3002 */
    @Test fun audioErrorExplainsWhereToCheckButClientErrorKeepsTheOldHint() {
        composer()
        fun failWith(why: SpeechFailure) {
            compose.onNodeWithTag("composer-field").performTouchInput { down(center) }
            waitTag("voice-listen")
            voice.sessions.last().out.trySend(SpeechEvent.Failed(why))
            compose.onNodeWithTag("composer-field").performTouchInput { up() }
        }
        failWith(SpeechFailure.MicUnavailable)
        waitTag("voice-toast")
        compose.onNodeWithText("\u9ea6\u514b\u98ce\u7528\u4e0d\u4e86\uff0c\u53ef\u80fd\u6b63\u88ab\u522b\u7684 App \u5360\u7740").assertExists()
        assertEquals(0, compose.onAllNodesWithTag("voice-sheet").fetchSemanticsNodes().size)
        failWith(SpeechFailure.AudioError)
        waitTag("voice-sheet")
        compose.onNodeWithText("\u9ea6\u514b\u98ce\u8fd8\u662f\u7528\u4e0d\u4e86").assertExists()
    }

    @Test fun slidingUpCancels() {
        composer()
        compose.onNodeWithTag("composer-field").performTouchInput { down(center) }
        waitTag("voice-listen")
        val session = voice.sessions.single()
        Thread.sleep(700)
        // \u6ed1\u8fc7\u5361\u7247\u4e0a\u6cbf\u624d\u662f\u53d6\u6d88(\u6ed1\u8fdb\u5361\u7247\u91cc\u662f\u76f4\u63a5\u53d1\u9001)
        val dy = liftTo(-40f)
        compose.onNodeWithTag("composer-field").performTouchInput { moveBy(androidx.compose.ui.geometry.Offset(0f, dy)) }
        // \u8f93\u5165\u680f\u548c\u4e0a\u9762\u7684\u5c0f\u80f6\u56ca\u90fd\u5199\u300c\u677e\u5f00 \u53d6\u6d88\u300d
        compose.waitUntil(5_000) { compose.onAllNodesWithText("\u677e\u5f00 \u53d6\u6d88", useUnmergedTree = true).fetchSemanticsNodes().size == 2 }
        compose.onNodeWithTag("composer-field").performTouchInput { up() }
        compose.waitUntil(5_000) { session.cancelled == 1 }
        assertEquals(0, session.released)
        waitNoTag("voice-listen")
        compose.onNodeWithTag("composer-field").assertTextEquals("")
    }

    @Test fun slidingIntoTheCardSendsWithWhatWasTyped() {
        composer("\u5e2e\u6211", sendVoice = true)
        compose.onNodeWithTag("composer-field").performTouchInput { down(center) }
        waitTag("voice-listen")
        val session = voice.sessions.single()
        session.out.trySend(SpeechEvent.Partial("\u8ba2\u660e\u5929", "\u7684\u7968"))
        Thread.sleep(700)
        val card = compose.onNodeWithTag("voice-listen").fetchSemanticsNode().boundsInRoot
        val dy = liftTo(card.height / 2)
        compose.onNodeWithTag("composer-field").performTouchInput { moveBy(androidx.compose.ui.geometry.Offset(0f, dy)) }
        compose.onNodeWithText("\u677e\u5f00 \u53d1\u9001", useUnmergedTree = true).assertExists()
        compose.onNodeWithTag("composer-field").performTouchInput { up() }
        compose.waitUntil(5_000) { session.released == 1 }
        session.out.trySend(SpeechEvent.Final("\u8ba2\u660e\u5929\u7684\u7968"))
        session.out.close()
        compose.waitUntil(5_000) { voiceSent.isNotEmpty() }
        assertEquals(listOf("\u5e2e\u6211\u8ba2\u660e\u5929\u7684\u7968"), voiceSent)
        compose.onNodeWithTag("composer-field").assertTextEquals("")
    }

    @Test fun withoutASendPathTheCardOnlyFills() {
        composer()
        compose.onNodeWithTag("composer-field").performTouchInput { down(center) }
        waitTag("voice-listen")
        val session = voice.sessions.single()
        Thread.sleep(700)
        val card = compose.onNodeWithTag("voice-listen").fetchSemanticsNode().boundsInRoot
        val dy = liftTo(card.height / 2)
        compose.onNodeWithTag("composer-field").performTouchInput { moveBy(androidx.compose.ui.geometry.Offset(0f, dy)) }
        compose.onNodeWithText("\u677e\u5f00 \u586b\u5165", useUnmergedTree = true).assertExists()
        compose.onNodeWithTag("composer-field").performTouchInput { up() }
        compose.waitUntil(5_000) { session.released == 1 }
        session.out.trySend(SpeechEvent.Final("\u8ba2\u660e\u5929\u7684\u7968"))
        session.out.close()
        waitNoTag("voice-listen")
        compose.onNodeWithTag("composer-field").assertTextEquals("\u8ba2\u660e\u5929\u7684\u7968")
    }

    /** \u5f15\u64ce\u4e0d\u53ef\u7528\u529f\u80fd\u4e5f\u4e0d\u6d88\u5931:\u6309\u4f4f\u7167\u5e38\u5f39\u300c\u8fd8\u4e0d\u80fd\u8bed\u97f3\u8f93\u5165\u300d\u8bf4\u660e\u9875(\u539f\u56e0 + \u53bb\u9009\u5f15\u64ce\u7684\u8def),\u6309\u4f4f\u4e86\u8bf4\u660e\u9875\u7559\u7740\u3002 */
    @Test fun unavailableEngineHoldShowsTheExplanationSheet() {
        composer(source = UnavailableVoice())
        compose.onNodeWithTag("composer-field").performTouchInput { down(center) }
        waitTag("voice-sheet")
        compose.onNodeWithText("\u8fd8\u4e0d\u80fd\u8bed\u97f3\u8f93\u5165").assertExists()
        // \u6309\u6ee1\u534a\u79d2\u4ee5\u4e0a\u662f\u6545\u610f\u6309\u4f4f:\u8bf4\u660e\u9875\u7559\u7740,\u4e0d\u6536
        Thread.sleep(700)
        compose.onNodeWithTag("composer-field").performTouchInput { up() }
        compose.waitForIdle()
        compose.onNodeWithTag("voice-sheet").assertExists()
    }

    /** \u5f15\u64ce\u4e0d\u53ef\u7528\u65f6\u77ed\u6309\u4ecd\u662f\u70b9\u6309:\u8bf4\u660e\u9875\u5f39\u8fc7\u4e5f\u8981\u6536\u6389\u3001\u8f93\u5165\u6846\u805a\u7126\u6253\u5b57(\u65b9\u6848A \u5bf9\u8bf4\u660e\u9875\u540c\u6837\u6210\u7acb)\u3002 */
    @Test fun unavailableEngineShortHoldFallsBackToTap() {
        composer(source = UnavailableVoice())
        compose.onNodeWithTag("composer-field").performTouchInput { down(center) }
        // 350ms:\u8fc7\u4e86\u8d77\u542c\u7684 300ms(\u8bf4\u660e\u9875\u5df2\u5f39)\u3001\u4e0d\u8db3\u534a\u79d2,\u677e\u624b\u5fc5\u987b\u56de\u9000\u70b9\u6309
        Thread.sleep(350)
        compose.onNodeWithTag("composer-field").performTouchInput { up() }
        waitNoTag("voice-sheet")
        compose.onNodeWithTag("composer-field").assertIsFocused()
    }

    /** \u5f15\u64ce\u4e0d\u53ef\u7528\u65f6\u70b9\u8bdd\u7b52:\u76f4\u63a5\u5f39\u8bf4\u660e\u9875,\u4e0d\u5f39\u300c\u6309\u4f4f\u8bf4\u8bdd\u300d\u90a3\u53e5\u8bef\u5bfc\u63d0\u793a\u3002 */
    @Test fun unavailableEngineMicTapOpensTheSheet() {
        composer(source = UnavailableVoice())
        waitTag("composer-mic")
        compose.onNodeWithTag("composer-mic").performClick()
        waitTag("voice-sheet")
        compose.onNodeWithText("\u8fd8\u4e0d\u80fd\u8bed\u97f3\u8f93\u5165").assertExists()
    }
}
