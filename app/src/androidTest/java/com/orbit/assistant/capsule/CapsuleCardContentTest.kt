package com.orbit.assistant.capsule

import com.orbit.assistant.ChineseUi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertTrue
import androidx.compose.ui.test.performTouchInput
import android.graphics.Bitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTextInput
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.orbit.assistant.task.ConfirmationCopy
import com.orbit.assistant.core.agent.TaskState
import com.orbit.assistant.ui.theme.OrbitTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CapsuleCardContentTest {
    @get:Rule(order = Int.MIN_VALUE) val chinese = ChineseUi()

    @get:Rule val compose = createComposeRule()

    private val calls = mutableListOf<String>()
    private val actions = object : CardActions {
        override fun collapse() { calls += "collapse" }
        override fun stop(runKey: String) { calls += "stop $runKey" }
        override fun takeOver(runKey: String) { calls += "takeOver $runKey" }
        override fun resume(runKey: String) { calls += "resume $runKey" }
        override fun answer(runKey: String, text: String) { calls += "answer $runKey $text" }
        override fun approve(runKey: String, requestKey: Int) { calls += "approve $runKey $requestKey" }
        override fun decline(runKey: String, requestKey: Int) { calls += "decline $runKey $requestKey" }
        override fun openOrbit(conversationId: String) { calls += "open $conversationId" }
        override fun zoom(on: Boolean) { calls += "zoom $on" }
        override fun openInput() { calls += "openInput" }
        override fun draft(text: String) { calls += "draft $text" }
        override fun send() { calls += "send" }
        override fun freshChat(fresh: Boolean) { calls += "fresh $fresh" }
        override fun loadEarlier() { calls += "earlier" }
        override fun captureScreen() { calls += "capture" }
        override fun dropScreen() { calls += "drop" }
        override fun hideCapsule() { calls += "hide" }
        override fun setFollowUpMode(mode: com.orbit.assistant.chat.ui.FollowUpMode) { calls += "mode:$mode" }
        override fun askQuit() { calls += "askQuit" }
        override fun cancelQuit() { calls += "cancelQuit" }
        override fun quit() { calls += "quit" }
        override fun teach() { calls += "teach" }
        override fun voiceChat() { calls += "voiceChat" }
    }

    private fun run(key: String, state: TaskState, kind: CapsuleKind, line: String = "", startedAt: Long? = null, ahead: Int = 0) =
        CardRun(CapsuleRun(key, "c-$key", state, goal = "\u4e70\u4e24\u652f\u7259\u818f"), kind, line, startedAt, ahead)

    private fun detail(r: CardRun) = CardView.Detail(r, CapsuleCards.content(r))

    private fun show(card: CardView, preview: Bitmap? = null, zoomed: Boolean = false, thread: ChatThread? = null, input: CardInputUi = CardInputUi()) {
        compose.setContent {
            OrbitTheme(dark = false, reduceMotion = true) {
                androidx.compose.runtime.CompositionLocalProvider(com.orbit.assistant.chat.ui.LocalScreenShots provides shots) {
                    CapsuleCard(card, preview, zoomed, actions, { if (it == null) null else "0:23" }, thread = thread, height = 420.dp, input = input)
                }
            }
        }
    }

    /** \u5047\u7684\u5c4f\u5e55\u5b58\u50a8:s1 \u662f\u8bbe\u7f6e\u9875\u7684\u4e00\u5c4f,s2 \u662f\u4e0d\u8ba9\u622a\u56fe\u7684\u9875\u9762\u3002 */
    private val at = java.time.LocalDateTime.of(2026, 10, 28, 19, 42).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
    private val shots = com.orbit.assistant.chat.ui.ScreenShots { _, id ->
        when (id) {
            "s1" -> com.orbit.assistant.chat.ui.ShownScreen(com.orbit.assistant.core.screen.user.UserScreen("s1", at, "com.android.settings", "\u8bbe\u7f6e"),
                Bitmap.createBitmap(90, 200, Bitmap.Config.ARGB_8888).asImageBitmap())
            "s2" -> com.orbit.assistant.chat.ui.ShownScreen(com.orbit.assistant.core.screen.user.UserScreen("s2", at, "com.example.bank", "\u94f6\u884c", blocked = true), null)
            else -> null
        }
    }

    private fun idleThread(vararg userTexts: String) = CapsuleThreads.build(
        userTexts.mapIndexed { i, t -> PastTurn(com.orbit.assistant.core.agent.Turn(t, "\u6536\u5230", "succeeded", runId = "r$i")) },
        CapsuleThreads.PAGE, emptyList(),
    )

    private fun footerTextLayout(text: String): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText(text, useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
        return results.single()
    }

    private fun assertEightDpVerticalLinkPadding(text: String) {
        val bounds = compose.onNodeWithText(text).fetchSemanticsNode().boundsInRoot
        val textHeight = footerTextLayout(text).size.height
        assertEquals(with(compose.density) { 16.dp.toPx() }, bounds.height - textHeight, 1f)
    }

    @Test fun shortFooterLinksStayOnOneRow() {
        val primary = "A primary link over sixteen chars"
        compose.setContent {
            OrbitTheme(dark = false, reduceMotion = true) {
                Box(Modifier.width(360.dp).testTag("short-footer")) {
                    FooterLinks(actions, primary to { calls += "primary" })
                }
            }
        }

        val first = compose.onNodeWithText(primary).fetchSemanticsNode().boundsInRoot
        val second = compose.onNodeWithText(CardCopy.HIDE_CAPSULE).fetchSemanticsNode().boundsInRoot
        val separator = compose.onNodeWithText("·").fetchSemanticsNode().boundsInRoot
        val footer = compose.onNodeWithTag("short-footer").fetchSemanticsNode().boundsInRoot
        assertEquals("measured short links stay together despite character count", first.center.y, second.center.y, 1f)
        assertTrue(first.right <= separator.left && separator.right <= second.left)
        assertTrue(first.left >= footer.left && second.right <= footer.right)
        assertEquals(1, footerTextLayout(primary).lineCount)
        assertEquals(1, footerTextLayout(CardCopy.HIDE_CAPSULE).lineCount)
        assertEightDpVerticalLinkPadding(primary)
        assertEightDpVerticalLinkPadding(CardCopy.HIDE_CAPSULE)
        compose.onNodeWithText(primary).performTouchInput { click(center) }
        compose.onNodeWithText(CardCopy.HIDE_CAPSULE).performTouchInput { click(center) }
        compose.runOnIdle { assertEquals(listOf("primary", "hide"), calls) }
    }

    @Test fun longFooterLinksWrapByMeasuredWidth() {
        // Twelve wide glyphs at large font need more width than the narrow card; a character-count rule would keep one row.
        val primary = "WWWWWWWWWWWW"
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = 2f)) {
                OrbitTheme(dark = false, reduceMotion = true) {
                    Box(Modifier.width(220.dp).testTag("long-footer")) {
                        FooterLinks(actions, primary to { calls += "primary" })
                    }
                }
            }
        }

        val first = compose.onNodeWithText(primary).fetchSemanticsNode().boundsInRoot
        val second = compose.onNodeWithText(CardCopy.HIDE_CAPSULE).fetchSemanticsNode().boundsInRoot
        val footer = compose.onNodeWithTag("long-footer").fetchSemanticsNode().boundsInRoot
        assertTrue("second complete link wraps below the first: $first / $second", first.bottom <= second.top + 1f)
        assertTrue(first.left >= footer.left && first.right <= footer.right)
        assertTrue(second.left >= footer.left && second.right <= footer.right)
        val primaryLayout = footerTextLayout(primary)
        val hideLayout = footerTextLayout(CardCopy.HIDE_CAPSULE)
        assertTrue("primary layout: ${primaryLayout.lineCount} lines, ${primaryLayout.size}", primaryLayout.lineCount > 1)
        assertTrue("primary clipped: ${primaryLayout.lineCount} lines, ${primaryLayout.size}", !primaryLayout.hasVisualOverflow)
        assertEquals(1, hideLayout.lineCount)
        val hideGlyphWidth = hideLayout.getLineRight(0) - hideLayout.getLineLeft(0)
        assertTrue("complete hide label fits its measured link: $hideGlyphWidth / ${hideLayout.size.width}", hideGlyphWidth <= hideLayout.size.width + 1f)
        assertEightDpVerticalLinkPadding(primary)
        assertEightDpVerticalLinkPadding(CardCopy.HIDE_CAPSULE)
        compose.onNodeWithText(primary).performTouchInput { click(center) }
        compose.onNodeWithText(CardCopy.HIDE_CAPSULE).performTouchInput { click(center) }
        compose.runOnIdle { assertEquals(listOf("primary", "hide"), calls) }
    }

    @Test fun threadShowsScreenMessageWithTagAndWords() {
        show(CardView.Chat("c1", title = "t"), thread = idleThread("[[screen:s1]]", "[[screen:s1]]\n\u7b2c\u4e09\u6761\u6709\u6ca1\u6709\u5751?", "[[screen:s2]]"))
        val tag = "\u4f60\u6b64\u523b\u7684\u5c4f\u5e55 · \u8bbe\u7f6e · 19:42"
        // \u5361\u7247\u505c\u5728\u6700\u65b0\u7684\u90a3\u51e0\u53e5:\u7b2c\u4e8c\u5c4f(\u5e26\u9644\u8a00)\u548c\u4e0d\u8ba9\u622a\u56fe\u7684\u90a3\u5c4f\u5728\u773c\u524d,\u7b2c\u4e00\u5c4f\u5728\u4e0a\u9762\u3001\u8fd8\u6ca1\u6392\u51fa\u6765
        compose.waitUntil(5_000) { compose.onAllNodesWithText(tag, useUnmergedTree = true).fetchSemanticsNodes().size == 1 }
        compose.onAllNodesWithTag("screen-thumb", useUnmergedTree = true).assertCountEquals(1)
        compose.onNodeWithText("\u7b2c\u4e09\u6761\u6709\u6ca1\u6709\u5751?", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText(com.orbit.assistant.chat.ui.ScreenCopy.BLOCKED, useUnmergedTree = true).assertIsDisplayed()
        // \u5e26\u5c4f\u5e55\u7684\u90a3\u53e5\u4e0d\u628a\u7f16\u53f7\u90a3\u4e00\u884c\u5f53\u6210\u5b57\u663e\u793a
        compose.onAllNodesWithText("[[screen:", substring = true, useUnmergedTree = true).assertCountEquals(0)
        // \u5f80\u4e0a\u7ffb\u5230\u7b2c\u4e00\u53e5:\u53ea\u53d1\u4e86\u5c4f\u5e55,\u6ca1\u6709\u9644\u8a00\u6c14\u6ce1
        compose.onNodeWithTag("capsule-thread").performScrollToIndex(0)
        compose.waitUntil(5_000) { compose.onAllNodesWithText(tag, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodesWithText(tag, useUnmergedTree = true)[0].assertIsDisplayed()
        compose.onAllNodesWithText("[[screen:", substring = true, useUnmergedTree = true).assertCountEquals(0)
    }

    @Test fun cameraButtonLeftOfInputCapturesScreen() {
        show(CardView.Chat("c1", title = "t"), thread = idleThread())
        compose.onNodeWithTag("capsule-camera").assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(listOf("capture"), calls) }
        val camera = compose.onNodeWithTag("capsule-camera").fetchSemanticsNode().boundsInRoot
        val field = compose.onNodeWithTag("capsule-input").fetchSemanticsNode().boundsInRoot
        assertTrue("\u622a\u5c4f\u6309\u94ae\u5728\u8f93\u5165\u6846\u5de6\u8fb9", camera.right <= field.left)
    }

    @Test fun attachmentChipShowsScreenAndCanBeSentOrRemoved() {
        val screen = com.orbit.assistant.core.screen.user.UserScreen("", at, "com.android.settings", "\u8bbe\u7f6e")
        val pending = PendingScreen(com.orbit.assistant.core.screen.user.CapturedScreen(byteArrayOf(1), screen),
            Bitmap.createBitmap(90, 200, Bitmap.Config.ARGB_8888).asImageBitmap())
        show(CardView.Chat("c1", title = "t"), thread = idleThread(), input = CardInputUi(screen = pending))
        compose.onNodeWithTag("capsule-attachment").assertIsDisplayed()
        compose.onNodeWithText(com.orbit.assistant.chat.ui.ScreenCopy.TAG, useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("\u8bbe\u7f6e · 19:42", useUnmergedTree = true).assertIsDisplayed()
        // \u53ea\u6302\u7740\u622a\u56fe\u3001\u6ca1\u5199\u5b57\u4e5f\u80fd\u76f4\u63a5\u53d1
        compose.onNodeWithTag("capsule-send").performClick()
        compose.onNodeWithTag("capsule-attachment-remove").performClick()
        compose.runOnIdle { assertEquals(listOf("send", "drop"), calls) }
    }

    @Test fun blockedChipSaysNotCaptured() {
        val screen = com.orbit.assistant.core.screen.user.UserScreen("", at, "com.example.bank", "\u94f6\u884c", blocked = true)
        show(CardView.Chat("c1", title = "t"), thread = idleThread(),
            input = CardInputUi(screen = PendingScreen(com.orbit.assistant.core.screen.user.CapturedScreen(null, screen), null)))
        compose.onNodeWithText(com.orbit.assistant.chat.ui.ScreenCopy.BLOCKED, useUnmergedTree = true).assertIsDisplayed()
    }

    private fun chat(r: CardRun) = CardView.Chat(r.run.conversationId, r, CapsuleCards.content(r))

    /** [n] \u8f6e\u95ee\u7b54,\u6bcf\u8f6e\u7684\u56de\u7b54 [lines] \u884c\u3002 */
    private fun history(n: Int, lines: Int = 1) = CapsuleThreads.build(
        (1..n).map { i -> PastTurn(com.orbit.assistant.core.agent.Turn("\u95ee\u9898 $i", (1..lines).joinToString("\n") { "\u56de\u7b54 $i \u7b2c $it \u884c" }, "succeeded", runId = "r$i")) },
        CapsuleThreads.PAGE, emptyList(),
    )

    @Test fun runningShowsStepsElapsedStopAndLink() {
        show(detail(run("a", TaskState.Running(3, "n", "tap"), CapsuleKind.Running, "\u5728\u641c\u7259\u818f", startedAt = 0L)))
        compose.onNodeWithText("\u4e70\u4e24\u652f\u7259\u818f").assertIsDisplayed()
        compose.onNodeWithText("\u5728\u5e72\u6d3b · 0:23").assertIsDisplayed()
        compose.onNodeWithText("\u5728\u641c\u7259\u818f").assertIsDisplayed()
        // \u505c\u6b62\u5728\u8f93\u5165\u6846\u53f3\u8fb9(\u9ed1\u8272\u505c\u6b62\u952e),\u4e0d\u518d\u5355\u72ec\u4e00\u4e2a\u6587\u5b57\u6309\u94ae
        compose.onAllNodesWithText(CardCopy.STOP).assertCountEquals(0)
        compose.onNodeWithContentDescription(CardCopy.STOP).performClick()
        compose.onNodeWithText(CardCopy.SEE_PROCESS).performClick()
        compose.onNodeWithContentDescription(CardCopy.COLLAPSE).performClick()
        assertEquals(listOf("stop a", "open c-a", "collapse"), calls)
    }

    @Test fun previewShowsAndZooms() {
        val frame = Bitmap.createBitmap(36, 80, Bitmap.Config.ARGB_8888)
        show(detail(run("a", TaskState.Running(3, "n", "tap"), CapsuleKind.Running, "\u5728\u641c")), preview = frame)
        compose.onNodeWithContentDescription(CardCopy.SCREEN).performClick()
        assertEquals(listOf("zoom true"), calls)
    }

    @Test fun zoomedClosesOnTap() {
        val frame = Bitmap.createBitmap(36, 80, Bitmap.Config.ARGB_8888)
        show(detail(run("a", TaskState.Running(3, "n", "tap"), CapsuleKind.Running, "\u5728\u641c")), preview = frame, zoomed = true)
        compose.onNodeWithTag("capsule-zoom").performClick()
        assertEquals(listOf("zoom false"), calls)
    }

    @Test fun noPreviewWithoutFrames() {
        show(detail(run("a", TaskState.Running(3, "n", "tap"), CapsuleKind.Running, "\u5728\u641c")))
        compose.onAllNodesWithTag("capsule-screen").assertCountEquals(0)
    }

    @Test fun takeoverHasTakeOverAndStop() {
        show(detail(run("a", TaskState.WaitingTakeover("payment", "\u8bf7\u8f93\u5165\u652f\u4ed8\u5bc6\u7801"), CapsuleKind.NeedTakeover, "\u9700\u8981\u4f60\uff1a\u4ed8\u6b3e")))
        compose.onNodeWithText("\u8bf7\u8f93\u5165\u652f\u4ed8\u5bc6\u7801").assertIsDisplayed()
        compose.onNodeWithText(CardCopy.TAKE_OVER).performClick()
        compose.onNodeWithText(CardCopy.STOP).performClick()
        assertEquals(listOf("takeOver a", "stop a"), calls)
    }

    @Test fun queuedTakeoverCannotTakeOverYet() {
        show(detail(run("a", TaskState.WaitingTakeover("login", "\u8bf7\u767b\u5f55"), CapsuleKind.NeedTakeover, "\u9700\u8981\u4f60\uff1a\u767b\u5f55", ahead = 1)))
        compose.onNodeWithText(CapsuleCards.QUEUED_AHEAD).assertIsDisplayed()
        compose.onAllNodesWithTag("capsule-card").assertCountEquals(1)
        compose.onNodeWithText(CardCopy.TAKE_OVER).assertDoesNotExist()
    }

    // \u53ea\u6709\u82b1\u94b1\u7684\u64cd\u4f5c\u8981\u540c\u610f:\u5361\u7247\u4e0a\u53ea\u6709\u300c\u53ea\u540c\u610f\u8fd9\u4e00\u6b21\u300d\u548c\u300c\u4e0d\u540c\u610f\u300d
    @Test fun confirmOffersOnceOrDecline() {
        val r = run("a", TaskState.Idle, CapsuleKind.NeedConfirm)
        show(CardView.Detail(r, CardContent.Confirm("\u8981\u4f60\u540c\u610f:\u4e0b\u5355", "\u91d1\u989d:¥19.9", 9)))
        compose.onNodeWithText(ConfirmationCopy.NOTE).assertIsDisplayed()
        compose.onNodeWithText(CardCopy.APPROVE_ONCE_ONLY).performClick()
        compose.onNodeWithText(CardCopy.DECLINE).performClick()
        assertEquals(listOf("approve a 9", "decline a 9"), calls)
    }

    @Test fun questionOptionsAnswer() {
        show(detail(run("a", TaskState.WaitingInput("\u8981\u54ea\u4e2a\uff1f", listOf("\u5927\u7684", "\u5c0f\u7684")), CapsuleKind.NeedAnswer)))
        compose.onNodeWithText("\u5c0f\u7684").performClick()
        assertEquals(listOf("answer a \u5c0f\u7684"), calls)
    }

    @Test fun questionInputOpensOnTap() {
        show(detail(run("a", TaskState.WaitingInput("\u51e0\u70b9\u51fa\u53d1\uff1f"), CapsuleKind.NeedAnswer)))
        compose.onNodeWithTag("capsule-input").performClick()
        assertEquals(listOf("openInput"), calls)
    }

    @Test fun openInputTypesAndSends() {
        var ui by mutableStateOf(CardInputUi(open = true))
        val typing = object : CardActions by actions {
            override fun draft(text: String) { ui = ui.copy(draft = text) }
        }
        val card = detail(run("a", TaskState.Running(1, "n"), CapsuleKind.Running, "\u5728\u641c"))
        compose.setContent {
            OrbitTheme(dark = false, reduceMotion = true) { CapsuleCard(card, null, false, typing, { null }, input = ui) }
        }
        compose.onNodeWithTag("capsule-field").performTextInput("\u6362\u6210\u8584\u8377\u5473")
        compose.onNodeWithContentDescription(CardCopy.SEND).performClick()
        assertEquals("\u6362\u6210\u8584\u8377\u5473", ui.draft)
        assertEquals(listOf("send"), calls)
    }

    @Test fun keptDraftShowsClosedAndTypingContinuesAtTheEnd() {
        var ui by mutableStateOf(CardInputUi(draft = "\u5e2e\u6211\u628a\u8fd9\u6bb5"))
        val typing = object : CardActions by actions {
            override fun draft(text: String) { ui = ui.copy(draft = text) }
        }
        val card = detail(run("a", TaskState.Running(1, "n"), CapsuleKind.Running, "\u5728\u641c"))
        compose.setContent {
            OrbitTheme(dark = false, reduceMotion = true) { CapsuleCard(card, null, false, typing, { null }, input = ui) }
        }
        compose.onNodeWithText("\u5e2e\u6211\u628a\u8fd9\u6bb5").assertIsDisplayed()
        ui = ui.copy(open = true)
        compose.onNodeWithTag("capsule-field").performTextInput("\u8bdd")
        compose.runOnIdle { assertEquals("\u5e2e\u6211\u628a\u8fd9\u6bb5\u8bdd", ui.draft) }
        // \u8bf4\u7684\u8bdd\u4ece\u5916\u9762\u63a5\u4e0a\u6765\u4e4b\u540e,\u63a5\u7740\u6253\u7684\u4e5f\u5728\u6700\u540e
        ui = ui.withSpoken("\u53d1\u7ed9\u5c0f\u738b")
        compose.onNodeWithTag("capsule-field").performTextInput("\u5427")
        compose.runOnIdle { assertEquals("\u5e2e\u6211\u628a\u8fd9\u6bb5\u8bdd\u53d1\u7ed9\u5c0f\u738b\u5427", ui.draft) }
    }

    @Test fun noInputWhileTakeoverOrConfirm() {
        show(detail(run("a", TaskState.WaitingTakeover("login", "\u8bf7\u767b\u5f55"), CapsuleKind.NeedTakeover, "\u9700\u8981\u4f60\uff1a\u767b\u5f55")))
        compose.onAllNodesWithTag("capsule-input").assertCountEquals(0)
    }

    @Test fun idleTeachStaysFoldedAboveTheInput() {
        show(CardView.Chat("c1", title = "\u4e70\u7259\u818f"), thread = history(1))
        compose.onNodeWithText("\u6559 Orbit").assertDoesNotExist()
        val shelf = compose.onNodeWithTag("capsule-teach-shelf").assertIsDisplayed().fetchSemanticsNode()
        val input = compose.onNodeWithTag("capsule-input").fetchSemanticsNode()
        assertTrue("\u7bad\u5934\u5728\u8f93\u5165\u680f\u4e0a\u65b9", shelf.boundsInRoot.bottom <= input.boundsInRoot.top)
        with(compose.density) {
            assertTrue("\u6536\u8d77\u65f6\u53ea\u7559\u4e00\u6761\u7bad\u5934", shelf.boundsInRoot.height <= 32.dp.toPx())
        }
        assertEquals("\u5c55\u5f00\u6559 Orbit", shelf.config[androidx.compose.ui.semantics.SemanticsProperties.StateDescription])
        compose.onNodeWithTag("capsule-teach-shelf").performClick()
        compose.onNodeWithText("\u6559 Orbit").assertIsDisplayed().performClick()
        assertEquals(listOf("teach"), calls)
        val opened = compose.onNodeWithTag("capsule-teach-shelf").fetchSemanticsNode()
        val inputAfter = compose.onNodeWithTag("capsule-input").fetchSemanticsNode()
        assertEquals("\u6536\u8d77\u6559 Orbit", opened.config[androidx.compose.ui.semantics.SemanticsProperties.StateDescription])
        assertTrue("\u5c55\u5f00\u540e\u7bad\u5934\u4ecd\u5728\u8f93\u5165\u680f\u4e0a\u65b9", opened.boundsInRoot.bottom <= inputAfter.boundsInRoot.top)
        compose.onNodeWithTag("capsule-teach-shelf").performClick()
        compose.onNodeWithText("\u6559 Orbit").assertDoesNotExist()
    }

    @Test fun idleShelfOffersVoiceChat() {
        show(CardView.Chat("c1", title = "\u4e70\u7259\u818f"), thread = history(1))
        compose.onNodeWithText("\u8bed\u97f3\u804a\u5929").assertDoesNotExist()
        compose.onNodeWithTag("capsule-teach-shelf").performClick()
        compose.onNodeWithText("\u8bed\u97f3\u804a\u5929").assertIsDisplayed().performClick()
        assertEquals(listOf("voiceChat"), calls)
    }

    @Test fun runningChatDoesNotShowTeachShelf() {
        val r = run("a", TaskState.Running(1, "n"), CapsuleKind.Running)
        show(chat(r), thread = CapsuleThreads.build(emptyList(), CapsuleThreads.PAGE, listOf(r)))
        compose.onAllNodesWithTag("capsule-teach-shelf").assertCountEquals(0)
        compose.onNodeWithText("\u6559 Orbit").assertDoesNotExist()
    }

    @Test fun idleCardContinuesOrStartsFresh() {
        show(CardView.Chat("c1", title = "\u4e70\u7259\u818f"), thread = history(1))
        compose.onNodeWithText("\u63a5\u7740\u300c\u4e70\u7259\u818f\u300d\u804a").assertIsDisplayed()
        compose.onNodeWithText("\u56de\u7b54 1 \u7b2c 1 \u884c").assertIsDisplayed()
        compose.onNodeWithText(CapsuleCards.HINT_START).assertIsDisplayed()
        compose.onNodeWithText(CardCopy.NEW_CHAT).performClick()
        assertEquals(listOf("fresh true"), calls)
    }

    @Test fun heldResumesOnlyWhenResumable() {
        show(detail(run("a", TaskState.Held(com.orbit.assistant.core.agent.GateReason("x", "\u7b49\u4f60\u6253\u5f00\u5b9a\u4f4d", resumable = true)), CapsuleKind.Held)))
        compose.onNodeWithText("\u7b49\u4f60\u6253\u5f00\u5b9a\u4f4d").assertIsDisplayed()
        compose.onNodeWithText(CardCopy.RESUME).performClick()
        assertEquals(listOf("resume a"), calls)
    }

    @Test fun finishedRunIsAChatCardWithItsConversation() {
        val r = run("a", TaskState.Succeeded("\u7259\u818f\u4e0b\u5355\u4e86"), CapsuleKind.Done)
        val past = listOf(PastTurn(com.orbit.assistant.core.agent.Turn("\u65e9", "\u65e9\u4e0a\u597d", "succeeded", runId = "r0")))
        val thread = CapsuleThreads.build(past, CapsuleThreads.PAGE, listOf(r)) { listOf("\u8d2d\u7269") }
        show(chat(r), thread = thread)
        // \u4e4b\u524d\u7684\u6765\u56de\u3001\u64cd\u4f5c\u8fc7 App \u7684\u90a3\u4e00\u884c\u548c\u56de\u7b54\u5168\u6587\u90fd\u5728;\u6ca1\u6709\u6b65\u9aa4\u548c\u5c0f\u753b\u9762
        // \u5bf9\u8bdd\u7684\u6807\u9898\u5c31\u662f\u7b2c\u4e00\u53e5\u300c\u65e9\u300d,\u4e0b\u9762\u7684\u6c14\u6ce1\u4e5f\u662f\u300c\u65e9\u300d:\u4e24\u5904\u90fd\u5728
        compose.onAllNodesWithText("\u65e9").assertCountEquals(2)
        compose.onNodeWithText("✓ \u8d2d\u7269 · \u529e\u597d\u4e86").assertIsDisplayed()
        compose.onNodeWithText("\u7259\u818f\u4e0b\u5355\u4e86").assertIsDisplayed()
        compose.onAllNodesWithTag("capsule-screen").assertCountEquals(0)
        compose.onNodeWithText(CapsuleCards.HINT_CONTINUE).assertIsDisplayed()
        compose.onNodeWithText(CardCopy.BACK_TO_ORBIT).performClick()
        assertEquals(listOf("open c-a"), calls)
    }

    @Test fun chatInputOpensOnTapAndStreamingChatHasStop() {
        val r = run("a", TaskState.Running(1, "n"), CapsuleKind.Running)
        show(chat(r), thread = CapsuleThreads.build(emptyList(), CapsuleThreads.PAGE, listOf(r)))
        compose.onNodeWithTag("capsule-input").performClick()
        compose.onNodeWithContentDescription(CardCopy.STOP).performClick()
        assertEquals(listOf("openInput", "stop a"), calls)
    }

    @Test fun chatQuestionKeepsItsOptionsPinned() {
        val r = run("a", TaskState.WaitingInput("\u8981\u54ea\u4e2a\uff1f", listOf("\u5927\u7684", "\u5c0f\u7684")), CapsuleKind.NeedAnswer)
        show(chat(r), thread = CapsuleThreads.build(emptyList(), CapsuleThreads.PAGE, listOf(r)))
        compose.onNodeWithText("\u8981\u54ea\u4e2a\uff1f").assertIsDisplayed()
        compose.onNodeWithText("\u5c0f\u7684").performClick()
        assertEquals(listOf("answer a \u5c0f\u7684"), calls)
    }

    @Test fun chatOpensAtTheLatestQuestionAndScrollsUpForEarlier() {
        show(CardView.Chat("c1", title = "\u95ee\u9898 1"), thread = history(25, lines = 3))
        // \u6253\u5f00\u65f6\u4ece\u6700\u65b0\u4e00\u95ee\u8bfb\u8d77
        compose.onNodeWithText("\u95ee\u9898 25").assertIsDisplayed()
        compose.onNodeWithText("\u95ee\u9898 20").assertIsNotDisplayed()
        repeat(30) { compose.onNodeWithTag("capsule-thread").performTouchInput { swipeDown() } }
        compose.onNodeWithText("\u95ee\u9898 16").assertIsDisplayed()
        // \u6eda\u5230\u9876:\u5f80\u524d\u591a\u52a0\u8f7d
        compose.runOnIdle { assertTrue("earlier" in calls) }
    }

    @Test fun longTakeoverScrollsWhileButtonsStay() {
        val body = (1..60).joinToString("\n") { "\u7b2c $it \u884c" }
        show(detail(run("a", TaskState.WaitingTakeover("login", body), CapsuleKind.NeedTakeover, "\u9700\u8981\u4f60\uff1a\u767b\u5f55")))
        // \u6574\u6bb5\u8bf4\u660e\u662f\u4e00\u4e2a\u6587\u5b57\u8282\u70b9:\u6309\u9ad8\u5ea6\u548c\u4f4d\u7f6e\u5224\u65ad——\u6eda\u52a8\u533a\u6bd4\u5168\u6587\u77ee,\u5f80\u4e0a\u6ed1\u6587\u5b57\u8ddf\u7740\u5f80\u4e0a\u8d70,\u6309\u94ae\u4e0d\u52a8
        val area = compose.onNodeWithTag("capsule-scroll").fetchSemanticsNode()
        val text = compose.onNodeWithText("\u7b2c 1 \u884c", substring = true).fetchSemanticsNode()
        org.junit.Assert.assertTrue("capped: ${area.size.height} < ${text.size.height}", area.size.height < text.size.height)
        val before = text.positionInRoot.y
        repeat(3) { compose.onNodeWithTag("capsule-scroll").performTouchInput { swipeUp() } }
        val after = compose.onNodeWithText("\u7b2c 1 \u884c", substring = true).fetchSemanticsNode().positionInRoot.y
        org.junit.Assert.assertTrue("scrolled: $after < $before", after < before)
        compose.onNodeWithText(CardCopy.TAKE_OVER).assertIsDisplayed()
        compose.onNodeWithText(CardCopy.SEE_PROCESS).assertIsDisplayed()
    }

    @Test fun chatCardIsFixedWhateverTheContent() {
        var card by mutableStateOf<CardView>(chat(run("b", TaskState.Succeeded("\u597d\u4e86"), CapsuleKind.Done)))
        var thread by mutableStateOf(history(1))
        compose.setContent {
            OrbitTheme(dark = false, reduceMotion = true) { CapsuleCard(card, null, false, actions, { null }, thread = thread, height = 420.dp) }
        }
        compose.onNodeWithTag("capsule-card").assertHeightIsEqualTo(420.dp)
        // \u6765\u56de\u518d\u957f\u4e5f\u662f\u8fd9\u4e48\u9ad8,\u5728\u91cc\u9762\u6eda
        thread = history(10, lines = 8)
        compose.waitForIdle()
        compose.onNodeWithTag("capsule-card").assertHeightIsEqualTo(420.dp)
        // \u7a7a\u95f2\u5361\u7247\u4e5f\u4e00\u6837
        card = CardView.Chat(null)
        thread = ChatThread(emptyList())
        compose.waitForIdle()
        compose.onNodeWithTag("capsule-card").assertHeightIsEqualTo(420.dp)
    }

    @Test fun taskCardWrapsItsContentAndTheChatCardDoesNot() {
        val height = 520.dp
        val frame = Bitmap.createBitmap(36, 80, Bitmap.Config.ARGB_8888)
        val r = run("a", TaskState.Running(3, "n", "tap"), CapsuleKind.Running, "\u5728\u641c")
        var card by mutableStateOf<CardView>(CardView.Detail(r, CardContent.Working(listOf("\u6253\u5f00\u8d2d\u7269", "\u641c\u7d22\u7259\u818f", "\u9009\u7b2c\u4e00\u4e2a"))))
        compose.setContent {
            OrbitTheme(dark = false, reduceMotion = true) { CapsuleCard(card, frame, false, actions, { null }, thread = history(1), height = height) }
        }
        val task = compose.onNodeWithTag("capsule-card").fetchSemanticsNode().size.height
        val screen = compose.onNodeWithTag("capsule-screen").fetchSemanticsNode().size.height
        val full = with(compose.density) { height.roundToPx() }
        // \u7559\u51fa\u5f15\u5bfc/\u6392\u961f\u63a7\u4ef6\u7684\u9ad8\u5ea6,\u8ba9\u672c\u4f8b\u4f4e\u4e8e\u4e0a\u9650:\u9a8c\u8bc1\u4efb\u52a1\u5361\u7247\u6309\u5185\u5bb9\u6536\u62e2,\u5bf9\u8bdd\u5361\u7247\u4ecd\u56fa\u5b9a\u9ad8
        assertTrue("wraps: $task < $full", task < full)
        assertTrue("fits the preview: $task > $screen", task > screen)
        compose.onNodeWithTag("capsule-screen").assertIsDisplayed()
        compose.onNodeWithText("\u9009\u7b2c\u4e00\u4e2a").assertIsDisplayed()
        // \u6362\u6210\u5bf9\u8bdd\u5361\u7247:\u56fa\u5b9a\u9ad8
        card = chat(run("a", TaskState.Succeeded("\u597d\u4e86"), CapsuleKind.Done))
        compose.waitForIdle()
        compose.onNodeWithTag("capsule-card").assertHeightIsEqualTo(height)
    }

    @Test fun longTaskCardIsCappedAndScrollsWhileButtonsStay() {
        val frame = Bitmap.createBitmap(36, 80, Bitmap.Config.ARGB_8888)
        val body = (1..60).joinToString("\n") { "\u7b2c $it \u884c" }
        show(detail(run("a", TaskState.WaitingTakeover("login", body), CapsuleKind.NeedTakeover, "\u9700\u8981\u4f60\uff1a\u767b\u5f55")), preview = frame)
        // \u8bf4\u660e\u518d\u957f,\u4efb\u52a1\u5361\u7247\u6700\u591a\u548c\u5bf9\u8bdd\u5361\u7247\u4e00\u6837\u9ad8,\u6587\u5b57\u5728\u91cc\u9762\u6eda,\u6309\u94ae\u548c\u94fe\u63a5\u8fd8\u770b\u5f97\u89c1
        compose.onNodeWithTag("capsule-card").assertHeightIsEqualTo(420.dp)
        val area = compose.onNodeWithTag("capsule-scroll").fetchSemanticsNode()
        val text = compose.onNodeWithText("\u7b2c 1 \u884c", substring = true).fetchSemanticsNode()
        assertTrue("capped: ${area.size.height} < ${text.size.height}", area.size.height < text.size.height)
        compose.onNodeWithTag("capsule-screen").assertIsDisplayed()
        compose.onNodeWithText(CardCopy.TAKE_OVER).assertIsDisplayed()
        compose.onNodeWithText(CardCopy.SEE_PROCESS).assertIsDisplayed()
    }

    /** \u4e0d\u5728\u5217\u8868\u91cc\u753b\u51fa\u6765(\u5df2\u7ecf\u6eda\u51fa\u53bb\u3001\u6ca1\u6392\u8fdb\u6765)\u4e5f\u7b97\u770b\u4e0d\u89c1\u3002 */
    private fun offScreen(text: String) {
        val nodes = compose.onAllNodesWithText(text)
        if (nodes.fetchSemanticsNodes().isNotEmpty()) nodes[0].assertIsNotDisplayed()
    }

    private fun working(n: Int) = CardView.Detail(
        run("a", TaskState.Running(3, "n", "tap"), CapsuleKind.Running, "\u5728\u641c"), CardContent.Working((1..n).map { "\u7b2c $it \u6b65" }),
    )

    @Test fun manyStepsFitThePreviewHeightNewestAtTheBottom() {
        val height = 520.dp
        val frame = Bitmap.createBitmap(36, 80, Bitmap.Config.ARGB_8888)
        var card by mutableStateOf<CardView>(working(30))
        compose.setContent {
            OrbitTheme(dark = false, reduceMotion = true) { CapsuleCard(card, frame, false, actions, { null }, height = height) }
        }
        val steps = compose.onNodeWithTag("capsule-steps").fetchSemanticsNode().size.height
        val screen = compose.onNodeWithTag("capsule-screen").fetchSemanticsNode().size.height
        val cardHeight = compose.onNodeWithTag("capsule-card").fetchSemanticsNode().size.height
        // \u6b65\u9aa4\u518d\u591a\u4e5f\u548c\u5c0f\u753b\u9762\u4e00\u6837\u9ad8;\u9ad8\u5ea6\u4e0a\u9650\u7ed9\u56fa\u5b9a\u63a7\u4ef6\u7559\u8db3\u7a7a\u95f4,\u5361\u7247\u4e0d\u88ab\u6b65\u9aa4\u6491\u5230\u4e0a\u9650
        assertTrue("steps fit the preview: $steps <= $screen", steps <= screen + 1)
        assertTrue("card not stretched: $cardHeight < ${with(compose.density) { height.roundToPx() }}", cardHeight < with(compose.density) { height.roundToPx() })
        compose.onNodeWithText("\u7b2c 30 \u6b65").assertIsDisplayed()
        offScreen("\u7b2c 1 \u6b65")
        // \u5728\u5e95\u90e8\u65f6\u6765\u4e86\u65b0\u7684\u4e00\u6b65:\u8ddf\u5230\u5b83
        card = working(31)
        compose.waitForIdle()
        compose.onNodeWithText("\u7b2c 31 \u6b65").assertIsDisplayed()
        compose.onNodeWithTag("capsule-card").assertHeightIsEqualTo(with(compose.density) { cardHeight.toDp() })
        // \u5f80\u4e0a\u7ffb\u5230\u6700\u65e9\u7684\u4e00\u6b65
        repeat(10) { compose.onNodeWithTag("capsule-steps").performTouchInput { swipeDown() } }
        compose.onNodeWithText("\u7b2c 1 \u6b65").assertIsDisplayed()
        // \u7ffb\u7740\u770b\u65f6\u6765\u4e86\u65b0\u7684\u4e00\u6b65:\u4e0d\u62fd\u56de\u5e95\u90e8
        card = working(32)
        compose.waitForIdle()
        compose.onNodeWithText("\u7b2c 1 \u6b65").assertIsDisplayed()
        offScreen("\u7b2c 32 \u6b65")
    }

    @Test fun stepsWithoutPreviewAreCappedAndFewStaysCompact() {
        var card by mutableStateOf<CardView>(working(2))
        compose.setContent {
            OrbitTheme(dark = false, reduceMotion = true) { CapsuleCard(card, null, false, actions, { null }, height = 420.dp) }
        }
        val few = compose.onNodeWithTag("capsule-card").fetchSemanticsNode().size.height
        compose.onNodeWithText("\u7b2c 1 \u6b65").assertIsDisplayed()
        card = working(40)
        compose.waitForIdle()
        val many = compose.onNodeWithTag("capsule-card").fetchSemanticsNode().size.height
        val full = with(compose.density) { 420.dp.roundToPx() }
        // \u6b65\u9aa4\u5c11\u65f6\u6309\u5185\u5bb9\u9ad8;\u591a\u4e86\u4e5f\u53ea\u5230\u6309\u4e3b\u5c4f\u5bbd\u9ad8\u6bd4\u7b97\u7684\u5c0f\u753b\u9762\u9ad8,\u4e0d\u6491\u5230\u6700\u9ad8
        assertTrue("few is compact: $few < $many", few < many)
        assertTrue("many is capped: $many < $full", many < full)
        compose.onNodeWithText("\u7b2c 40 \u6b65").assertIsDisplayed()
        offScreen("\u7b2c 1 \u6b65")
    }

    @Test fun chatAnswerRendersMarkdownInsideTheCard() {
        val answer = "## \u7ed3\u679c\n\n**\u7259\u818f**\u5df2\u4e0b\u5355\n\n| \u5546\u54c1 | \u6570\u91cf | \u5355\u4ef7 | \u5c0f\u8ba1 | \u5907\u6ce8 |\n|---|---|---|---|---|\n| \u8584\u8377\u5473\u7259\u818f\u7279\u5927\u53f7\u5bb6\u5ead\u88c5 | 2 | ¥9.95 | ¥19.9 | \u660e\u5929\u9001\u5230\u5bb6\u95e8\u53e3 |\n\n[\u8ba2\u5355\u8be6\u60c5](https://example.com/order)"
        val past = listOf(PastTurn(com.orbit.assistant.core.agent.Turn("\u4e70\u7259\u818f", answer, "succeeded", runId = "r1")))
        show(CardView.Chat("c1", title = "\u4e70\u7259\u818f"), thread = CapsuleThreads.build(past, CapsuleThreads.PAGE, emptyList()))
        // \u6807\u8bb0\u4e0d\u518d\u539f\u6837\u9732\u51fa\u6765
        compose.onNodeWithText("\u7ed3\u679c").assertExists()
        compose.onNodeWithText("\u7259\u818f\u5df2\u4e0b\u5355").assertExists()
        compose.onNodeWithText("\u8584\u8377\u5473\u7259\u818f\u7279\u5927\u53f7\u5bb6\u5ead\u88c5").assertExists()
        compose.onAllNodesWithText("|", substring = true).assertCountEquals(0)
        compose.onAllNodesWithText("**", substring = true).assertCountEquals(0)
        compose.onAllNodesWithText("\u8ba2\u5355\u8be6\u60c5", substring = true).assertCountEquals(1)
        // \u5bbd\u8868\u683c\u5728\u81ea\u5df1\u90a3\u5757\u91cc\u5de6\u53f3\u6ed1,\u5361\u7247\u4e0d\u53d8\u5bbd
        val card = compose.onNodeWithTag("capsule-card").fetchSemanticsNode().boundsInRoot
        val thread = compose.onNodeWithTag("capsule-thread").fetchSemanticsNode().boundsInRoot
        assertTrue("thread inside card: $thread in $card", thread.right <= card.right && thread.left >= card.left)
    }

    @Test fun headerReportsItsHandleAndDraggingItTapsNothing() {
        var handle: android.graphics.Rect? = null
        val card = detail(run("a", TaskState.Running(1, "n"), CapsuleKind.Running, "\u5728\u641c"))
        compose.setContent {
            OrbitTheme(dark = false, reduceMotion = true) {
                CapsuleCard(card, null, false, actions, { null }, height = 420.dp, onHandle = { handle = it })
            }
        }
        compose.runOnIdle { assertTrue("header bounds reported", handle?.isEmpty == false) }
        // \u5728\u6807\u9898\u680f\u4e0a\u62d6(\u5305\u62ec\u4ece\u6536\u8d77\u6309\u94ae\u4e0a\u5f00\u59cb\u62d6):\u4e0d\u6536\u8d77\u3001\u4e0d\u70b9\u5230\u4efb\u4f55\u6309\u94ae
        compose.onNodeWithTag("capsule-header").performTouchInput { swipeDown() }
        compose.onNodeWithContentDescription(CardCopy.COLLAPSE).performTouchInput { swipe(center, center + Offset(0f, 300f)) }
        compose.runOnIdle { assertEquals(emptyList<String>(), calls) }
    }

    @Test fun steerInputOffersGuidingOrQueueing() {
        show(detail(run("a", TaskState.Running(1, "\u5728\u641c"), CapsuleKind.Running, "\u5728\u641c")))
        compose.onNodeWithTag("capsule-follow-up-mode").assertIsDisplayed()
        compose.onNodeWithTag("capsule-follow-up-queue").performClick()
        compose.runOnIdle { assertEquals(listOf("mode:Queue"), calls) }
    }

    @Test fun queuedLineOpensTheChatWhenThereAreQueuedFollowUps() {
        compose.setContent {
            OrbitTheme(dark = false, reduceMotion = true) {
                CapsuleCard(
                    detail(run("a", TaskState.Running(1, "\u5728\u641c"), CapsuleKind.Running, "\u5728\u641c")), null, false, actions, { null },
                    height = 420.dp, queuedCount = 2, onQueued = { calls += "openQueued" },
                )
            }
        }
        compose.onNodeWithTag("capsule-queued").assertIsDisplayed().performClick()
        compose.onNodeWithText("\u6392\u961f\u4e2d · 2 \u4ef6", substring = true).assertIsDisplayed()
        compose.runOnIdle { assertEquals(listOf("openQueued"), calls) }
    }

    /** \u6807\u9898\u680f\u7684\u7535\u6e90\u6309\u94ae\u53ea\u95ee\u4e00\u53e5,\u4e0d\u76f4\u63a5\u9000;\u786e\u8ba4\u5361\u7247\u91cc\u300c\u9000\u51fa\u300d\u300c\u53d6\u6d88\u300d\u5404\u8d70\u5404\u7684\u3002 */
    @Test fun quitIsConfirmedInsideTheCard() {
        show(detail(run("a", TaskState.Running(1, "n"), CapsuleKind.Running, "\u5728\u641c")))
        compose.onNodeWithContentDescription("\u5b8c\u5168\u9000\u51fa Orbit").performClick()
        compose.runOnIdle { assertEquals(listOf("askQuit"), calls) }
    }

    @Test fun quitCardOffersQuitAndCancel() {
        compose.setContent {
            OrbitTheme(dark = false, reduceMotion = true) { QuitCard(actions, 420.dp) }
        }
        compose.onNodeWithText("\u5b8c\u5168\u9000\u51fa Orbit").assertIsDisplayed()
        compose.onNodeWithText("\u4e0b\u6b21\u6253\u5f00 Orbit \u5c31\u56de\u6765\u3002", substring = true).assertIsDisplayed()
        compose.onNodeWithTag("capsule-quit").performClick()
        compose.onNodeWithTag("capsule-quit-cancel").performClick()
        compose.runOnIdle { assertEquals(listOf("quit", "cancelQuit"), calls) }
    }

    @Test fun chatThreadShowsScrollToBottomWhenAwayFromTailAndReturnsOnClick() {
        val longAnswer = (1..30).joinToString("\n\n") { "\u80f6\u56ca\u7b2c $it \u6bb5\u56de\u7b54\u5185\u5bb9" } + "\n\n\u80f6\u56ca\u7ed3\u5c3e\u6807\u8bb0-CAPSULE_END"
        val past = listOf(
            PastTurn(com.orbit.assistant.core.agent.Turn("\u7b2c\u4e00\u53e5", "\u7b2c\u4e00\u6761\u56de\u590d", "succeeded", runId = "r1")),
            PastTurn(com.orbit.assistant.core.agent.Turn("\u7b2c\u4e8c\u53e5", longAnswer, "succeeded", runId = "r2")),
        )
        show(CardView.Chat("c1", title = "\u7b2c\u4e8c\u53e5"), thread = CapsuleThreads.build(past, CapsuleThreads.PAGE, emptyList()))

        // \u6253\u5f00\u65f6\u951a\u70b9\u505c\u5728\u6700\u540e\u4e00\u95ee\u5f00\u5934,\u56de\u7b54\u8d85\u8fc7\u5361\u7247\u9ad8\u5ea6,\u76f4\u63a5\u663e\u793a\u56de\u5230\u5e95\u90e8\u6309\u94ae
        compose.waitUntil(5_000) {
            compose.onAllNodesWithTag("capsule-scroll-to-bottom").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("capsule-scroll-to-bottom").assertIsDisplayed().performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithTag("capsule-scroll-to-bottom").fetchSemanticsNodes().isEmpty()
        }
        compose.onNodeWithText("CAPSULE_END", substring = true).assertIsDisplayed()

        // \u5f80\u4e0a\u7ffb\u770b\u5386\u53f2\u540e\u518d\u6b21\u51fa\u73b0
        repeat(3) { compose.onNodeWithTag("capsule-thread").performTouchInput { swipeDown() } }
        compose.waitUntil(5_000) {
            compose.onAllNodesWithTag("capsule-scroll-to-bottom").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("capsule-scroll-to-bottom").performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithTag("capsule-scroll-to-bottom").fetchSemanticsNodes().isEmpty()
        }
        compose.onNodeWithText("CAPSULE_END", substring = true).assertIsDisplayed()
    }
}
