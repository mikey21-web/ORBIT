package com.orbit.assistant.chat.ui

import com.orbit.assistant.ChineseUi
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.click
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.orbit.assistant.chat.ConversationStore
import com.orbit.assistant.chat.DeleteImpact
import com.orbit.assistant.core.agent.QuoteMessage
import com.orbit.assistant.core.agent.TaskState
import com.orbit.assistant.core.agent.Turn
import com.orbit.assistant.settings.Prerequisites
import com.orbit.assistant.settings.RecommendedTaskStore
import com.orbit.assistant.takeover.Takeover
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

/**
 * \u4fa7\u680f\u957f\u6309\u4e00\u6761\u5bf9\u8bdd\u5728\u539f\u5730\u5f39\u51fa\u83dc\u5355(\u7f6e\u9876\u3001\u6539\u540d\u3001\u5220\u9664,\u70b9\u5916\u9762\u6536\u8d77):\u5220\u9664\u5148\u786e\u8ba4\u3001\u5220\u6389\u3001\u5217\u8868\u5f53\u573a\u66f4\u65b0;\u6539\u540d\u540e\u5217\u8868\u6362\u6210\u65b0\u540d\u5b57;\u7f6e\u9876\u540e\u6392\u5230\u6700\u4e0a\u9762\u5e26\u56fe\u9489\u3002
 * \u8fd8\u6709\u5bf9\u8bdd\u9875\u91cc\u957f\u6309\u56de\u7b54\u3001\u7528\u6237\u7684\u8bdd\u5f39\u51fa\u590d\u5236 / \u5f15\u7528 / \u9009\u62e9\u6587\u5b57:\u9009\u62e9\u6587\u5b57\u540e\u80fd\u9009\u4e2d,\u5f15\u7528\u968f\u4e0b\u4e00\u53e5\u8bdd\u53d1\u51fa\u53bb\u3002\u4e0d\u7528\u771f\u673a\u7684\u4efb\u52a1\u73af\u5883\u3002
 */
@RunWith(AndroidJUnit4::class)
class ChatDeleteAndSelectTest {
    @get:Rule(order = Int.MIN_VALUE) val chinese = ChineseUi()

    @get:Rule val compose = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val store = ConversationStore(File(context.cacheDir, "chat-delete-test-" + UUID.randomUUID()))
    private val recommendations = RecommendedTaskStore(File(context.cacheDir, "recommendations-" + UUID.randomUUID())).also {
        it.ensureLoaded { emptyList() }
    }
    private val removed = mutableListOf<String>()
    private val started = mutableListOf<String>()

    private val actions = object : TaskActions {
        override fun start(goal: String, conversationId: String) { started += goal }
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

    private fun vm(impact: DeleteImpact = DeleteImpact(runningTask = false, schedules = 0), parallel: Boolean = false, attachments: Boolean = false) = ChatViewModel(
        CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
        MutableStateFlow(TaskState.Idle), MutableStateFlow(Takeover.Stage.None), actions, store,
        deletionImpact = { impact },
        removeConversation = { removed += it; store.delete(it) },
        branchTitle = { it + " · \u5206\u652f" },
        parallelFlag = { parallel }, sandboxReady = MutableStateFlow(attachments),
        io = Dispatchers.Main.immediate,
    )

    private fun show(vm: ChatViewModel, drawerOpen: Boolean) {
        compose.setContent {
            ChatWithDrawer(
                vm, Prerequisites.Check(emptyList()), reduceMotion = true,
                conversations = { store.list() }, conversationChanges = store.changes, conversationTitle = store::title,
                onSettings = {}, reopen = drawerOpen,
            ) { open ->
                ChatScreen(vm, Prerequisites.Check(emptyList()), MutableStateFlow(null), MutableStateFlow(false), reduceMotion = true,
                    onOpenDrawer = open, openSettings = {}, recommendations = recommendations)
            }
        }
        compose.waitForIdle()
    }

    @Test fun typingNewDraftKeepsFocusAndBothDraftsCanBeReopenedFromTheDrawer() {
        val vm = vm()
        show(vm, drawerOpen = false)
        compose.onNodeWithTag("composer-field").performClick().performTextInput("\u7b2c\u4e00\u4efd\u8349\u7a3f")
        compose.onNodeWithTag("composer-field").assertIsFocused()
        compose.onNode(hasContentDescription("\u65b0\u5bf9\u8bdd") and hasAnyAncestor(hasTestTag("drawer")).not()).performClick()
        compose.onNodeWithTag("composer-field").assert(hasText(""))
        compose.onNodeWithTag("composer-field").performTextReplacement("\u7b2c\u4e8c\u4efd\u8349\u7a3f")
        compose.onNodeWithContentDescription("\u83dc\u5355").performClick()
        compose.onNode(hasTestTag("conversation-row") and hasText("\u7b2c\u4e00\u4efd\u8349\u7a3f")).performClick()
        compose.onNodeWithTag("composer-field").assertTextContains("\u7b2c\u4e00\u4efd\u8349\u7a3f")
        compose.onNodeWithContentDescription("\u83dc\u5355").performClick()
        compose.onNode(hasTestTag("conversation-row") and hasText("\u7b2c\u4e8c\u4efd\u8349\u7a3f")).performClick()
        compose.onNodeWithTag("composer-field").assertTextContains("\u7b2c\u4e8c\u4efd\u8349\u7a3f")
        assertTrue(started.isEmpty())
    }

    @Test fun parallelConversationSwitchRestoresTextAttachmentAndQuoteTogether() {
        store.append("a", Turn("\u5929\u6c14", "\u6674", "succeeded"))
        store.append("b", Turn("\u8ba2\u7968", "\u597d\u4e86", "succeeded"))
        val vm = vm(parallel = true, attachments = true)
        compose.runOnUiThread { vm.openConversation("a") }
        show(vm, drawerOpen = false)
        compose.onNodeWithTag("composer-field").performTextReplacement("\u4e0b\u5468\u7684\u5b89\u6392")
        compose.runOnUiThread {
            vm.quote(QuoteMessage.From.Orbit, "\u6674")
            vm.attach(listOf("content://test/plan.pdf"))
        }
        compose.waitForIdle()
        compose.onNodeWithText("plan.pdf").assertExists()
        compose.onNodeWithContentDescription("\u83dc\u5355").performClick()
        compose.onNode(hasScrollAction() and hasAnyAncestor(hasTestTag("drawer"))).performScrollToNode(hasText("\u8ba2\u7968"))
        compose.onNode(hasTestTag("conversation-row") and hasText("\u8ba2\u7968")).performClick()
        compose.onNodeWithTag("composer-field").assert(hasText(""))
        compose.onNodeWithText("plan.pdf").assertDoesNotExist()
        compose.onNodeWithTag("composer-field").performTextReplacement("\u5468\u672b\u7684\u8f66\u7968")
        compose.onNodeWithContentDescription("\u83dc\u5355").performClick()
        compose.onNode(hasTestTag("conversation-row") and hasText("\u5929\u6c14")).performClick()
        compose.onNodeWithTag("composer-field").assertTextContains("\u4e0b\u5468\u7684\u5b89\u6392")
        compose.onNodeWithText("plan.pdf").assertExists()
        compose.onNodeWithContentDescription("\u53bb\u6389\u5f15\u7528").assertExists()
        compose.onNodeWithContentDescription(AttachCopy.ADD).assertExists()
        assertTrue(started.isEmpty())
    }

    @Test fun savedStateRestoresConversationTextsIntoARecreatedModel() {
        val restoration = androidx.compose.ui.test.junit4.StateRestorationTester(compose)
        var current: ChatViewModel? = null
        restoration.setContent {
            val model = androidx.compose.runtime.remember { vm() }
            current = model
            ChatScreen(model, Prerequisites.Check(emptyList()), MutableStateFlow(null), MutableStateFlow(false),
                reduceMotion = true, onOpenDrawer = {}, openSettings = {}, recommendations = recommendations)
        }
        compose.runOnIdle { current!!.openConversation("a") }
        compose.onNodeWithTag("composer-field").performTextReplacement("A preserved")
        compose.runOnIdle { current!!.openConversation("b") }
        compose.onNodeWithTag("composer-field").performTextReplacement("B preserved")
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithTag("composer-field").assertTextContains("B preserved")
        compose.runOnIdle { current!!.openConversation("a") }
        compose.onNodeWithTag("composer-field").assertTextContains("A preserved")
    }

    @Test fun longPressARowAsksThenDeletes() {
        store.append("a", Turn("\u67e5\u5929\u6c14", "\u6674", "succeeded"))
        store.setTitle("a", "\u5929\u6c14")
        store.append("b", Turn("\u8ba2\u7968", "\u597d\u4e86", "succeeded"))
        val vm = vm(DeleteImpact(runningTask = true, schedules = 2))
        show(vm, drawerOpen = true)

        compose.onNodeWithText("\u5929\u6c14").performTouchInput { longClick() }
        compose.onNodeWithTag("drawer-menu-delete").performClick()
        compose.onNodeWithText("\u5220\u9664\u8fd9\u4e2a\u5bf9\u8bdd\uff1f").assertExists()
        val body = compose.onNodeWithTag("delete-conversation-body").fetchSemanticsNode().config
            .getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text)?.joinToString { it.text }.orEmpty()
        assertTrue(body, "\u5929\u6c14" in body && "\u505c\u6b62" in body && "2" in body && "\u4fdd\u7559" in body)

        // \u53d6\u6d88:\u4ec0\u4e48\u90fd\u4e0d\u5220
        compose.onNodeWithText("\u53d6\u6d88").performClick()
        compose.waitForIdle()
        assertTrue(removed.isEmpty())

        compose.onNodeWithText("\u5929\u6c14").performTouchInput { longClick() }
        compose.onNodeWithTag("drawer-menu-delete").performClick()
        compose.onNodeWithTag("confirm-delete-conversation").performClick()
        compose.waitForIdle()
        compose.waitUntil(5_000) { removed.isNotEmpty() }
        assertEquals(listOf("a"), removed)
        assertEquals(0, compose.onAllNodesWithText("\u5929\u6c14").fetchSemanticsNodes().size)
        compose.onNodeWithText("\u8ba2\u7968").assertExists()
    }

    /** \u591a\u9009\u6279\u91cf\u5220\u9664:\u9876\u90e8\u300c\u591a\u9009\u300d\u8fdb\u5165,\u52fe\u9009 / \u5168\u9009,\u5e95\u90e8\u5199\u7740\u5df2\u9009\u51e0\u6761;\u786e\u8ba4\u5f39\u7a97\u5199\u660e\u5220\u51e0\u4e2a\u3001\u505c\u51e0\u4e2a\u4efb\u52a1;\u5220\u5b8c\u5217\u8868\u5f53\u573a\u53ea\u5269\u6ca1\u9009\u7684\u3002 */
    @Test fun selectModeDeletesSeveralChatsAtOnce() {
        listOf("a" to "\u5929\u6c14", "b" to "\u8ba2\u7968", "c" to "\u5468\u62a5").forEach { (id, title) ->
            store.append(id, Turn("\u8bf4\u8bf4 $title", "\u597d", "succeeded"))
            store.setTitle(id, title)
        }
        val vm = vm(DeleteImpact(runningTask = true, schedules = 2))
        show(vm, drawerOpen = true)

        // \u4e0a\u6e38\u5df2\u5c06\u591a\u9009\u5165\u53e3\u79fb\u5230\u4f1a\u8bdd\u7684\u957f\u6309\u83dc\u5355,\u5e76\u9ed8\u8ba4\u9009\u4e2d\u8be5\u4f1a\u8bdd\u3002
        compose.onNodeWithText("\u5929\u6c14").performTouchInput { longClick() }
        compose.onNodeWithTag("drawer-menu-select").performClick()
        compose.onNodeWithText("\u5df2\u9009 1 \u6761").assertExists()
        compose.onNode(hasTestTag("conversation-row") and hasText("\u5929\u6c14")).performClick()
        compose.waitForIdle()
        // \u6bcf\u884c\u5de6\u8fb9\u51fa\u73b0\u52fe\u9009\u6846;\u70b9\u4e00\u884c\u662f\u52fe\u9009,\u4e0d\u518d\u662f\u6253\u5f00\u5bf9\u8bdd
        compose.onAllNodesWithTag("conversation-check", useUnmergedTree = true).assertCountEquals(3)
        compose.onNodeWithText("\u5df2\u9009 0 \u6761").assertExists()
        compose.onNodeWithTag("drawer-delete-selected").assertIsNotEnabled()

        // \u5168\u9009 / \u53d6\u6d88\u5168\u9009
        compose.onNodeWithTag("drawer-select-all").performClick()
        compose.onNodeWithText("\u5df2\u9009 3 \u6761").assertExists()
        compose.onNodeWithTag("drawer-select-all").performClick()
        compose.onNodeWithText("\u5df2\u9009 0 \u6761").assertExists()

        // \u52fe\u4e24\u6761
        compose.onNode(hasTestTag("conversation-row") and hasText("\u5929\u6c14")).performClick()
        compose.onNode(hasTestTag("conversation-row") and hasText("\u5468\u62a5")).performClick()
        compose.onNodeWithText("\u5df2\u9009 2 \u6761").assertExists()

        compose.onNodeWithTag("drawer-delete-selected").performClick()
        compose.onNodeWithText("\u5220\u9664\u9009\u4e2d\u7684\u5bf9\u8bdd\uff1f").assertExists()
        val body = compose.onNodeWithTag("delete-many-conversation-body").fetchSemanticsNode().config
            .getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text)?.joinToString { it.text }.orEmpty()
        assertTrue(body, "2" in body && "\u505c\u6b62" in body && "4" in body && "\u4fdd\u7559" in body)

        // \u53d6\u6d88:\u4ec0\u4e48\u90fd\u4e0d\u5220,\u8fd8\u5728\u591a\u9009\u91cc
        compose.onNodeWithTag("dismiss-delete-many-conversation").performClick()
        compose.waitForIdle()
        assertTrue(removed.isEmpty())
        compose.onNodeWithText("\u5df2\u9009 2 \u6761").assertExists()

        compose.onNodeWithTag("drawer-delete-selected").performClick()
        compose.onNodeWithTag("confirm-delete-many-conversation").performClick()
        compose.waitUntil(5_000) { removed.size == 2 }
        assertEquals(setOf("a", "c"), removed.toSet())
        compose.waitForIdle()
        assertEquals(0, compose.onAllNodesWithText("\u5929\u6c14").fetchSemanticsNodes().size)
        assertEquals(0, compose.onAllNodesWithText("\u5468\u62a5").fetchSemanticsNodes().size)
        compose.onNode(hasScrollAction() and hasAnyAncestor(hasTestTag("drawer"))).performScrollToNode(hasText("\u8ba2\u7968"))
        compose.onNodeWithText("\u8ba2\u7968").assertExists()
        // \u5220\u5b8c\u81ea\u52a8\u9000\u51fa\u591a\u9009
        compose.onNodeWithTag("drawer-select-bar").assertDoesNotExist()
        compose.onNodeWithTag("drawer-select-cancel").assertDoesNotExist()
        compose.onNode(hasTestTag("conversation-row") and hasText("\u8ba2\u7968")).performClick()
        compose.waitUntil(5_000) { vm.ui.value.conversationId == "b" }
    }

    /** \u957f\u6309\u5728\u539f\u5730\u5f39\u51fa\u83dc\u5355:\u62ac\u8d77\u7684\u90a3\u4e00\u884c(\u8fd8\u662f\u90a3\u4e2a\u6807\u9898)\u548c\u4e09\u9879\u7f6e\u9876\u3001\u6539\u540d\u3001\u5220\u9664;\u53ea\u662f\u6253\u5f00\u83dc\u5355\u4ec0\u4e48\u90fd\u4e0d\u6539\u3002 */
    @Test fun longPressShowsTheThreeActions() {
        store.append("a", Turn("\u67e5\u5929\u6c14", "\u6674", "succeeded"))
        store.setTitle("a", "\u5929\u6c14")
        show(vm(), drawerOpen = true)

        compose.onNodeWithText("\u5929\u6c14").performTouchInput { longClick() }
        compose.onNodeWithTag("drawer-menu").assertExists()
        compose.onNodeWithTag("drawer-menu-pin").assert(hasText("\u7f6e\u9876"))
        compose.onNodeWithTag("drawer-menu-rename").assert(hasText("\u6539\u540d"))
        compose.onNodeWithTag("drawer-menu-delete").assert(hasText("\u5220\u9664"))
        compose.onNodeWithText("\u53d6\u6d88\u7f6e\u9876").assertDoesNotExist()
        // \u83dc\u5355\u5f00\u7740\u65f6\u540e\u9762\u7684\u5185\u5bb9\u4e0d\u7ed9\u65e0\u969c\u788d\u8bfb,\u53ea\u5269\u62ac\u8d77\u7684\u90a3\u4e00\u884c
        assertEquals(1, compose.onAllNodesWithText("\u5929\u6c14").fetchSemanticsNodes().size)
        assertEquals("\u5929\u6c14", store.title("a"))
        assertEquals(null, store.pinnedAt("a"))
    }

    /** \u70b9\u83dc\u5355\u5916\u9762\u6536\u8d77\u83dc\u5355,\u4ec0\u4e48\u90fd\u4e0d\u6539;\u4fa7\u680f\u91cc\u90a3\u4e00\u884c\u8fd8\u5728\u3002 */
    @Test fun tappingOutsideClosesTheMenu() {
        store.append("a", Turn("\u67e5\u5929\u6c14", "\u6674", "succeeded"))
        store.setTitle("a", "\u5929\u6c14")
        show(vm(), drawerOpen = true)

        compose.onNodeWithText("\u5929\u6c14").performTouchInput { longClick() }
        compose.onNodeWithTag("drawer-menu-pin").assertExists()
        // \u53f3\u4e0b\u89d2:\u83dc\u5355\u9760\u5de6\u63a5\u5728\u90a3\u4e00\u884c\u4e0b\u9762,\u78b0\u4e0d\u5230
        compose.onNodeWithTag("drawer-menu").performTouchInput { click(percentOffset(0.95f, 0.95f)) }
        compose.waitForIdle()
        compose.onNodeWithTag("drawer-menu").assertDoesNotExist()
        compose.onNodeWithTag("drawer-menu-pin").assertDoesNotExist()
        compose.onNodeWithText("\u5929\u6c14").assertExists()
        assertTrue(removed.isEmpty())
        assertEquals("\u5929\u6c14", store.title("a"))
        assertEquals(null, store.pinnedAt("a"))
    }

    /** \u6539\u540d:\u8f93\u5165\u6846\u91cc\u662f\u73b0\u5728\u7684\u6807\u9898,\u6362\u6210\u65b0\u7684\u4fdd\u5b58;\u5217\u8868\u5f53\u573a\u6362\u540d\u5b57,\u5b58\u4e0b\u7684\u4e5f\u662f\u65b0\u7684\u3002 */
    @Test fun renameUpdatesTheRow() {
        store.append("a", Turn("\u67e5\u5929\u6c14", "\u6674", "succeeded"))
        store.setTitle("a", "\u5929\u6c14")
        show(vm(), drawerOpen = true)

        compose.onNodeWithText("\u5929\u6c14").performTouchInput { longClick() }
        compose.onNodeWithTag("drawer-menu-rename").performClick()
        compose.onNodeWithTag("rename-conversation-field").assert(hasText("\u5929\u6c14"))
        compose.onNodeWithTag("rename-conversation-field").performTextReplacement("   ")
        compose.onNodeWithTag("confirm-rename-conversation").assertIsNotEnabled()
        compose.onNodeWithTag("rename-conversation-field").performTextReplacement("\u4e0a\u6d77\u51fa\u884c")
        compose.onNodeWithTag("confirm-rename-conversation").performClick()
        compose.waitForIdle()
        compose.waitUntil(5_000) { compose.onAllNodesWithText("\u4e0a\u6d77\u51fa\u884c").fetchSemanticsNodes().isNotEmpty() }
        assertEquals(0, compose.onAllNodesWithText("\u5929\u6c14").fetchSemanticsNodes().size)
        assertEquals("\u4e0a\u6d77\u51fa\u884c", store.title("a"))
        // \u4e4b\u540e\u624d\u5230\u7684\u8d77\u597d\u7684\u6807\u9898\u4e0d\u76d6\u6389
        assertTrue(!store.setTitle("a", "\u5929\u6c14"))
    }

    /** \u7f6e\u9876:\u6392\u5230\u300c\u7f6e\u9876\u300d\u4e00\u6bb5\u6700\u4e0a\u9762\u3001\u5e26\u56fe\u9489;\u518d\u53d6\u6d88\u7f6e\u9876\u56de\u5230\u300c\u6700\u8fd1\u300d\u3002 */
    @Test fun pinMovesTheRowToTheTop() {
        store.append("a", Turn("\u67e5\u5929\u6c14", "\u6674", "succeeded"))
        store.setTitle("a", "\u5929\u6c14")
        store.append("b", Turn("\u8ba2\u7968", "\u597d\u4e86", "succeeded"))
        show(vm(), drawerOpen = true)
        compose.onAllNodesWithTag("conversation-pin", useUnmergedTree = true).assertCountEquals(0)

        compose.onNodeWithText("\u5929\u6c14").performTouchInput { longClick() }
        compose.onNodeWithTag("drawer-menu-pin").assert(hasText("\u7f6e\u9876")).performClick()
        compose.waitForIdle()
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("conversation-pin", useUnmergedTree = true).fetchSemanticsNodes().size == 1 }
        compose.onNodeWithText("\u7f6e\u9876").assertExists()
        compose.onAllNodesWithTag("conversation-row")[0].assert(hasText("\u5929\u6c14"))
        assertTrue(store.pinnedAt("a") != null)

        compose.onNodeWithText("\u5929\u6c14").performTouchInput { longClick() }
        compose.onNodeWithTag("drawer-menu-pin").assert(hasText("\u53d6\u6d88\u7f6e\u9876")).performClick()
        compose.waitForIdle()
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("conversation-pin", useUnmergedTree = true).fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithText("\u7f6e\u9876").assertDoesNotExist()
        assertEquals(null, store.pinnedAt("a"))
    }

    // \u957f\u6309\u6d88\u606f\u5f39\u51fa\u83dc\u5355;\u9009\u300c\u9009\u62e9\u6587\u5b57\u300d\u540e\u90a3\u6761\u6362\u56de\u7cfb\u7edf\u7684\u957f\u6309\u9009\u4e2d,\u4fa7\u680f\u4e0d\u8ddf\u7740\u6253\u5f00
    @Test fun answerAndUserTextAreSelectableFromTheMenu() {
        store.append("s", Turn("\u4eca\u5929\u5929\u6c14\u600e\u4e48\u6837", "\u4e0a\u6d77\u4eca\u5929**\u6674**,\u8be6\u89c1 [\u5929\u6c14](https://example.com)", "succeeded"))
        val vm = vm()
        compose.runOnUiThread { vm.openConversation("s") }
        show(vm, drawerOpen = false)

        compose.onNode(hasText("\u4e0a\u6d77\u4eca\u5929", substring = true) and hasAnyAncestor(hasTestTag("selectable-answer"))).assertDoesNotExist()
        compose.onNodeWithText("\u4e0a\u6d77\u4eca\u5929", substring = true).performTouchInput { longClick() }
        compose.onNodeWithTag("message-menu-select").assert(hasText("\u9009\u62e9\u6587\u5b57")).performClick()
        compose.waitForIdle()
        val answer = compose.onNode(hasText("\u4e0a\u6d77\u4eca\u5929", substring = true) and hasAnyAncestor(hasTestTag("selectable-answer")))
        answer.assertExists()
        answer.performTouchInput { longClick() }
        compose.waitForIdle()
        compose.onNodeWithTag("message-menu").assertDoesNotExist()
        compose.onNodeWithTag("drawer").assertIsNotDisplayed()

        compose.onNodeWithText("\u4eca\u5929\u5929\u6c14\u600e\u4e48\u6837").performTouchInput { longClick() }
        compose.onNodeWithTag("message-menu-select").performClick()
        compose.waitForIdle()
        compose.onNode(hasText("\u4eca\u5929\u5929\u6c14\u600e\u4e48\u6837") and hasAnyAncestor(hasTestTag("selectable-user"))).assertExists()
    }

    // \u957f\u6309\u56de\u7b54\u9009\u300c\u5f15\u7528\u300d:\u8f93\u5165\u6846\u4e0a\u65b9\u51fa\u73b0\u5f15\u7528\u5c0f\u6761,\u5199\u4e00\u53e5\u53d1\u51fa\u53bb,\u5f15\u7528\u8ddf\u7740\u8fd9\u53e5\u8bdd\u4ea4\u7ed9\u4efb\u52a1,\u5c0f\u6761\u6d88\u5931;\u6c14\u6ce1\u4e0a\u65b9\u663e\u793a\u5f15\u7684\u90a3\u6761
    @Test fun longPressQuoteThenSend() {
        store.append("q", Turn("\u4eca\u5929\u5929\u6c14\u600e\u4e48\u6837", "\u4e0a\u6d77\u4eca\u5929**\u6674**", "succeeded"))
        val vm = vm()
        compose.runOnUiThread { vm.openConversation("q") }
        show(vm, drawerOpen = false)

        compose.onNodeWithText("\u4e0a\u6d77\u4eca\u5929\u6674").performTouchInput { longClick() }
        compose.onNodeWithTag("message-menu-copy").assert(hasText("\u590d\u5236"))
        compose.onNodeWithTag("message-menu-quote").assert(hasText("\u5f15\u7528")).performClick()
        compose.waitForIdle()
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("message-menu").fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithTag("quote-chip").assertExists()

        compose.onNodeWithTag("composer-field").performTextReplacement("\u90a3\u660e\u5929\u5462")
        compose.onNodeWithContentDescription("\u53d1\u9001").performClick()
        compose.waitForIdle()
        assertEquals(listOf("> [Quoting your earlier reply]\n> \u4e0a\u6d77\u4eca\u5929\u6674\n\n\u90a3\u660e\u5929\u5462"), started)
        compose.onNodeWithTag("quote-chip").assertDoesNotExist()
        compose.onNodeWithTag("sent-quote").assertExists()

        // × \u53bb\u6389\u5f15\u7528
        compose.runOnUiThread { vm.quote(QuoteMessage.From.You, "\u4eca\u5929\u5929\u6c14\u600e\u4e48\u6837") }
        compose.onNodeWithContentDescription("\u53bb\u6389\u5f15\u7528").performClick()
        compose.onNodeWithTag("quote-chip").assertDoesNotExist()
    }

    // \u957f\u6309\u4e00\u6761\u7b54\u5b8c\u7684\u56de\u7b54\u300c\u4ece\u8fd9\u91cc\u5206\u652f\u300d:\u590d\u5236\u5230\u8fd9\u4e00\u8f6e(\u542b),\u5207\u5230\u65b0\u5bf9\u8bdd,\u6807\u9898\u5e26\u540e\u7f00,\u539f\u5bf9\u8bdd\u4e0d\u53d8
    @Test fun branchFromAnAnswerOpensTheCopiedChat() {
        store.append("s", Turn("\u4eca\u5929\u5929\u6c14\u600e\u4e48\u6837", "\u4e0a\u6d77\u4eca\u5929\u6674", "succeeded"))
        store.append("s", Turn("\u90a3\u660e\u5929\u5462", "\u660e\u5929\u591a\u4e91", "succeeded"))
        val vm = vm()
        compose.runOnUiThread { vm.openConversation("s") }
        show(vm, drawerOpen = false)

        compose.onNodeWithText("\u660e\u5929\u591a\u4e91").performTouchInput { longClick() }
        compose.onNodeWithTag("message-menu-branch").assert(hasText("\u4ece\u8fd9\u91cc\u5206\u652f")).performClick()
        compose.waitUntil(10_000) { vm.ui.value.conversationId != "s" }
        val branch = vm.ui.value.conversationId
        assertNotNull(branch)
        assertEquals(listOf("\u4eca\u5929\u5929\u6c14\u600e\u4e48\u6837", "\u90a3\u660e\u5929\u5462"), store.turns(branch!!).map { it.userText })
        assertEquals("\u4eca\u5929\u5929\u6c14\u600e\u4e48\u6837 · \u5206\u652f", store.title(branch))
        assertEquals(store.branchOrigin(branch)?.parentId, "s")
        assertEquals(listOf("\u4eca\u5929\u5929\u6c14\u600e\u4e48\u6837", "\u90a3\u660e\u5929\u5462"), vm.ui.value.exchanges.map { it.goal })
        // \u539f\u5bf9\u8bdd\u8fd8\u662f\u4e24\u8f6e
        assertEquals(2, store.turns("s").size)
    }

    // \u957f\u6309\u81ea\u5df1\u8bf4\u8fc7\u7684\u8bdd\u300c\u4ece\u8fd9\u91cc\u91cd\u65b0\u95ee\u300d:\u590d\u5236\u8fd9\u4e00\u8f6e\u4e4b\u524d,\u8f93\u5165\u6846\u9884\u586b\u539f\u8bdd,\u4e0d\u81ea\u52a8\u53d1\u9001
    @Test fun retryFromAUserMessagePrefillsTheNewChat() {
        store.append("s", Turn("\u4eca\u5929\u5929\u6c14\u600e\u4e48\u6837", "\u4e0a\u6d77\u4eca\u5929\u6674", "succeeded"))
        store.append("s", Turn("\u90a3\u660e\u5929\u5462", "\u660e\u5929\u591a\u4e91", "succeeded"))
        val vm = vm()
        compose.runOnUiThread { vm.openConversation("s") }
        show(vm, drawerOpen = false)

        compose.onNodeWithText("\u90a3\u660e\u5929\u5462").performTouchInput { longClick() }
        compose.onNodeWithTag("message-menu-branch-retry").assert(hasText("\u4ece\u8fd9\u91cc\u91cd\u65b0\u95ee")).performClick()
        compose.waitUntil(10_000) { vm.ui.value.conversationId != "s" }
        val branch = vm.ui.value.conversationId
        assertNotNull(branch)
        assertEquals(listOf("\u4eca\u5929\u5929\u6c14\u600e\u4e48\u6837"), store.turns(branch!!).map { it.userText })
        assertEquals(false, store.branchOrigin(branch)?.afterTurn)
        compose.onNodeWithTag("composer-field").assertTextContains("\u90a3\u660e\u5929\u5462")
    }
}
