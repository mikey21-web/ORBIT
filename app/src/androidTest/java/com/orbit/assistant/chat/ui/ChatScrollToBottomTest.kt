package com.orbit.assistant.chat.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.orbit.assistant.ChineseUi
import com.orbit.assistant.chat.ConversationStore
import com.orbit.assistant.core.agent.TaskState
import com.orbit.assistant.core.agent.Turn
import com.orbit.assistant.settings.Prerequisites
import com.orbit.assistant.settings.RecommendedTaskStore
import com.orbit.assistant.takeover.Takeover
import com.orbit.assistant.ui.theme.OrbitTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

/**
 * \u804a\u5929\u9875\u4e0a\u6ed1\u79bb\u5f00\u672b\u5c3e\u65f6\u5728\u8f93\u5165\u680f\u4e0a\u65b9\u6d6e\u51fa\u300c\u56de\u5230\u5e95\u90e8\u300d\u73bb\u7483\u5706\u6309\u94ae\uff1b
 * \u70b9\u51fb\u540e\u5e73\u6ed1\u6eda\u56de\u672b\u5c3e\uff08\u542b\u6700\u540e\u4e00\u6761\u8d85\u8fc7\u4e00\u5c4f\u7684\u60c5\u51b5\uff09\u5e76\u9690\u85cf\u6309\u94ae\uff1b\u53f3\u4e0b\u89d2\u6709\u5c0f\u7a97\u65f6\u907f\u5f00\u5b83\u3002
 */
@RunWith(AndroidJUnit4::class)
class ChatScrollToBottomTest {
    @get:Rule(order = Int.MIN_VALUE) val chinese = ChineseUi()

    @get:Rule val compose = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val store = ConversationStore(File(context.cacheDir, "chat-scroll-test-" + UUID.randomUUID()))
    private val recommendations = RecommendedTaskStore(File(context.cacheDir, "recommendations-" + UUID.randomUUID())).also {
        it.ensureLoaded { emptyList() }
    }

    private val actions = object : TaskActions {
        override fun start(goal: String, conversationId: String) {}
        override fun cancel() {}
        override fun resume() {}
        override fun takeOver() {}
        override fun handBack() {}
        override fun finishedMyself() {}
        override fun skip() {}
        override fun answer(text: String) {}
        override fun approve(key: Int) {}
        override fun decline(key: Int) {}
    }

    private fun vm(
        taskState: MutableStateFlow<TaskState> = MutableStateFlow(TaskState.Idle),
        screenOpen: MutableStateFlow<Boolean> = MutableStateFlow(false),
    ) = ChatViewModel(
        CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
        taskState,
        MutableStateFlow(Takeover.Stage.None),
        actions,
        store,
        screenOpen = screenOpen,
        io = Dispatchers.Main.immediate,
    )

    private fun show(vm: ChatViewModel, reduceMotion: Boolean = false) {
        compose.setContent {
            OrbitTheme {
                ChatScreen(
                    vm,
                    Prerequisites.Check(emptyList()),
                    MutableStateFlow(null),
                    MutableStateFlow(false),
                    reduceMotion = reduceMotion,
                    onOpenDrawer = {},
                    openSettings = {},
                    recommendations = recommendations,
                )
            }
        }
        compose.waitForIdle()
    }

    private fun waitButtonVisible() {
        compose.waitUntil(5_000) {
            compose.onAllNodesWithTag("scroll-to-bottom").fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun waitButtonGone() {
        compose.waitUntil(5_000) {
            compose.onAllNodesWithTag("scroll-to-bottom").fetchSemanticsNodes().isEmpty()
        }
    }

    @Test
    fun shortConversationDoesNotShowScrollToBottomButton() {
        store.append("short", Turn("\u4f60\u597d", "\u4f60\u597d\uff0c\u6709\u4ec0\u4e48\u53ef\u4ee5\u5e2e\u4f60\u7684\uff1f", "succeeded"))
        val vm = vm()
        compose.runOnUiThread { vm.openConversation("short") }
        show(vm)

        compose.onNodeWithText("\u4f60\u597d\uff0c\u6709\u4ec0\u4e48\u53ef\u4ee5\u5e2e\u4f60\u7684\uff1f").assertIsDisplayed()
        compose.onNodeWithTag("scroll-to-bottom").assertDoesNotExist()
    }

    @Test
    fun scrollingUpShowsButtonAndTappingReturnsToLatestMessage() {
        for (i in 1..20) {
            store.append("long", Turn("\u7b2c $i \u8f6e\u63d0\u95ee", "\u8fd9\u662f\u7b2c $i \u8f6e\u7684\u56de\u7b54\u5185\u5bb9\uff0c\u7528\u4e8e\u6491\u8d77\u8db3\u591f\u957f\u7684\u5bf9\u8bdd\u5386\u53f2\u5217\u8868\u3002", "succeeded"))
        }
        val vm = vm()
        compose.runOnUiThread { vm.openConversation("long") }
        show(vm)

        compose.onNodeWithText("\u7b2c 20 \u8f6e\u7684\u56de\u7b54\u5185\u5bb9", substring = true).assertIsDisplayed()
        compose.onNodeWithTag("scroll-to-bottom").assertDoesNotExist()

        repeat(3) {
            compose.onNodeWithTag("chat-list").performTouchInput { swipeDown() }
        }
        waitButtonVisible()
        compose.onNodeWithContentDescription("\u56de\u5230\u5e95\u90e8").assertIsDisplayed().performClick()

        waitButtonGone()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("\u7b2c 20 \u8f6e\u7684\u56de\u7b54\u5185\u5bb9", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("\u7b2c 20 \u8f6e\u7684\u56de\u7b54\u5185\u5bb9", substring = true).assertIsDisplayed()
    }

    @Test
    fun veryLongFinalAnswerScrollsAllTheWayToItsEnd() {
        for (i in 1..5) {
            store.append("tall", Turn("\u524d\u7f6e\u95ee\u9898 $i", "\u524d\u7f6e\u56de\u7b54 $i", "succeeded"))
        }
        val lines = (1..45).joinToString("\n\n") { "\u7b2c $it \u6bb5\u957f\u6b63\u6587\uff1a\u8865\u5145\u8db3\u591f\u591a\u884c\u6587\u5b57\u8ba9\u6700\u540e\u4e00\u6761\u56de\u7b54\u8d85\u8fc7\u6574\u5c4f\u9ad8\u5ea6\u3002" }
        val finalAnswer = "$lines\n\n\u6700\u540e\u4e00\u884c\u7ed3\u5c3e\u6807\u8bb0-TAIL_END"
        store.append("tall", Turn("\u5c55\u5f00\u957f\u56de\u7b54", finalAnswer, "succeeded"))

        val vm = vm()
        compose.runOnUiThread { vm.openConversation("tall") }
        show(vm)

        repeat(4) {
            compose.onNodeWithTag("chat-list").performTouchInput { swipeDown() }
        }
        waitButtonVisible()
        compose.onNodeWithTag("scroll-to-bottom").performClick()

        waitButtonGone()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("TAIL_END", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("TAIL_END", substring = true).assertIsDisplayed()
    }

    @Test
    fun activePipShiftsButtonAwayFromBottomEndCorner() {
        for (i in 1..15) {
            store.append("pip", Turn("\u5386\u53f2\u6b65\u9aa4 $i", "\u5386\u53f2\u7ed3\u679c $i", "succeeded"))
        }
        val taskState = MutableStateFlow<TaskState>(TaskState.Idle)
        val screenOpen = MutableStateFlow(false)
        val vm = vm(taskState, screenOpen)
        compose.runOnUiThread {
            vm.openConversation("pip")
            vm.send("\u6b63\u5728\u6267\u884c\u7684\u4efb\u52a1", Prerequisites.Check(emptyList()))
        }
        taskState.value = TaskState.Running(step = 1, note = "\u6b63\u5728\u64cd\u4f5c\u624b\u673a")
        screenOpen.value = true
        show(vm, reduceMotion = true)

        repeat(3) {
            compose.onNodeWithTag("chat-list").performTouchInput { swipeDown() }
        }
        waitButtonVisible()

        val buttonBounds = compose.onNodeWithTag("scroll-to-bottom").getBoundsInRoot()
        val pipNodes = compose.onAllNodesWithTag("pip-window").fetchSemanticsNodes()
        assertTrue("expected pip-window to be displayed", pipNodes.isNotEmpty())
        val pipBounds = compose.onNodeWithTag("pip-window").getBoundsInRoot()
        assertTrue(
            "expected scroll-to-bottom ($buttonBounds) to stay left of bottom-end pip ($pipBounds)",
            buttonBounds.right <= pipBounds.left || buttonBounds.bottom <= pipBounds.top,
        )
    }
}
