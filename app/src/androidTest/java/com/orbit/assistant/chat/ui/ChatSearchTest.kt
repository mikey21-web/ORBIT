package com.orbit.assistant.chat.ui

import com.orbit.assistant.ChineseUi
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.orbit.assistant.chat.ConversationStore
import com.orbit.assistant.core.agent.TaskState
import com.orbit.assistant.core.agent.Turn
import com.orbit.assistant.settings.Prerequisites
import com.orbit.assistant.takeover.Takeover
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

/**
 * \u4fa7\u680f\u641c\u7d22:\u8f93\u5165\u6807\u9898\u91cc\u7684\u8bcd\u3001\u6b63\u6587\u91cc\u7684\u8bcd\u90fd\u80fd\u5217\u51fa\u5bf9\u8bdd;\u6e05\u7a7a\u540e\u56de\u5230\u5165\u53e3\u548c\u539f\u6765\u7684\u5217\u8868;\u70b9\u7ed3\u679c\u6253\u5f00\u90a3\u4e2a\u5bf9\u8bdd\u3002
 * \u4e0d\u7528\u771f\u673a\u7684\u4efb\u52a1\u73af\u5883\u3002
 */
@RunWith(AndroidJUnit4::class)
class ChatSearchTest {
    @get:Rule(order = Int.MIN_VALUE) val chinese = ChineseUi()

    @get:Rule val compose = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val store = ConversationStore(File(context.cacheDir, "chat-search-test-" + UUID.randomUUID()))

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

    private fun vm() = ChatViewModel(
        CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
        MutableStateFlow(TaskState.Idle), MutableStateFlow(Takeover.Stage.None), actions, store,
        io = Dispatchers.Main.immediate,
    )

    private fun show(vm: ChatViewModel) {
        compose.setContent {
            ChatWithDrawer(
                vm, Prerequisites.Check(emptyList()), reduceMotion = true,
                conversations = { store.list() }, conversationChanges = store.changes, conversationTitle = store::title,
                search = store.search,
                onSettings = {}, reopen = true,
            ) { open ->
                ChatScreen(vm, Prerequisites.Check(emptyList()), MutableStateFlow(null), MutableStateFlow(false), reduceMotion = true,
                    onOpenDrawer = open, openSettings = {})
            }
        }
        compose.waitForIdle()
    }

    private fun awaitRow(title: String) {
        compose.waitUntil(5_000) {
            compose.onAllNodes(hasTestTag("conversation-row") and hasText(title)).fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test fun searchesTitleAndBodyClearsAndOpensTheResult() {
        store.append("a", Turn("\u8ba2\u7968", "\u9a8c\u8bc1\u7801\u4e00\u76f4\u8fc7\u4e0d\u53bb", "failed"))
        store.append("b", Turn("\u67e5\u5929\u6c14", "\u660e\u5929\u6674", "succeeded"))
        val vm = vm()
        show(vm)

        // \u6807\u9898\u547d\u4e2d
        compose.onNodeWithTag("drawer-search").performClick().performTextInput("\u8ba2\u7968")
        awaitRow("\u8ba2\u7968")
        compose.onNodeWithText("\u641c\u7d22\u7ed3\u679c").assertExists()

        // \u6b63\u6587\u547d\u4e2d:\u6807\u9898\u662f\u300c\u8ba2\u7968\u300d,\u641c\u7684\u662f\u56de\u7b54\u91cc\u7684\u8bcd
        compose.onNodeWithTag("drawer-search").performTextReplacement("\u9a8c\u8bc1\u7801")
        awaitRow("\u8ba2\u7968")
        compose.onNode(hasTestTag("conversation-row") and hasText("\u8ba2\u7968"))
            .assert(hasText("\u9a8c\u8bc1\u7801", substring = true))

        // \u4ec0\u4e48\u90fd\u6ca1\u6709
        compose.onNodeWithTag("drawer-search").performTextReplacement("\u6ca1\u6709\u8fd9\u4e2a\u8bcd")
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("\u6ca1\u6709\u627e\u5230\u300c\u6ca1\u6709\u8fd9\u4e2a\u8bcd\u300d").fetchSemanticsNodes().isNotEmpty()
        }

        // \u6e05\u7a7a:\u5165\u53e3\u56de\u6765,\u641c\u7d22\u6846\u7684\u6e05\u9664\u6309\u94ae\u6d88\u5931
        compose.onNodeWithTag("drawer-search-clear").performClick()
        compose.onNodeWithTag("drawer-search-clear").assertDoesNotExist()
        compose.onNodeWithContentDescription("\u65b0\u5bf9\u8bdd").assertExists()

        // \u518d\u641c\u53e6\u4e00\u4e2a\u5bf9\u8bdd,\u70b9\u7ed3\u679c\u6253\u5f00\u5b83
        compose.onNodeWithTag("drawer-search").performTextReplacement("\u5929\u6c14")
        awaitRow("\u67e5\u5929\u6c14")
        compose.onNode(hasTestTag("conversation-row") and hasText("\u67e5\u5929\u6c14")).performClick()
        compose.waitUntil(5_000) { vm.ui.value.conversationId == "b" }
    }
}
