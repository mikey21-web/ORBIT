package com.orbit.assistant.files.ui

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.orbit.assistant.ChineseUi
import com.orbit.assistant.chat.ConversationStore
import com.orbit.assistant.core.agent.AttachmentLines
import com.orbit.assistant.core.agent.TaskState
import com.orbit.assistant.core.agent.Turn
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
import com.orbit.assistant.chat.ui.ChatViewModel
import com.orbit.assistant.chat.ui.TaskActions

/** \u6587\u4ef6\u5e93\u591a\u9009:\u52fe\u4e24\u884c\u3001\u5e95\u90e8\u8ba1\u6570\u3001\u5168\u9009/\u53d6\u6d88\u3001\u52a0\u5165\u5f85\u53d1\u680f\u3002\u590d\u5236\u7528\u5047\u5b9e\u73b0,\u4e0d\u78b0\u771f\u5b9e\u5de5\u4f5c\u533a\u3002 */
@RunWith(AndroidJUnit4::class)
class FileLibrarySelectTest {
    @get:Rule(order = Int.MIN_VALUE) val chinese = ChineseUi()
    @get:Rule val compose = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val store = ConversationStore(File(context.cacheDir, "file-library-select-" + UUID.randomUUID()))
    private val added = mutableListOf<String>()
    private val batches = mutableListOf<Pair<String, List<LibraryFileHandle>>>()
    private val shares = mutableListOf<List<LibraryFileHandle>>()
    private var shareOutcome: LibraryShareOutcome? = null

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
        sandboxReady = MutableStateFlow(true), io = Dispatchers.Main.immediate,
    )

    private fun seed() {
        store.append("a", Turn(
            AttachmentLines.compose("look", listOf("/workspace/a.txt" to "1 B", "/workspace/b.txt" to "2 B")),
            "", "succeeded",
        ))
        store.setTitle("a", "A conversation")
    }

    private fun show(fromDrawer: Boolean) {
        val model = vm()
        compose.setContent {
            FileLibraryScreen(
                model,
                initialConversation = if (fromDrawer) null else "a",
                fromDrawer = fromDrawer,
                onBack = {},
                onAdded = { id -> added += id; true },
                conversationStore = store,
                addBatch = { _, _, target, sources, progress ->
                    progress(sources.size, sources.size)
                    batches += target to sources
                    LibraryBatchOutcome(sources.size, 0, 0, emptyList())
                },
                shareBatch = { _, sources, progress ->
                    progress(sources.size, sources.size)
                    shares += sources
                    shareOutcome ?: LibraryShareOutcome(sources.size, emptyList())
                },
            )
        }
        compose.waitUntil(5_000) {
            compose.onAllNodesWithTag("file-library-row").fetchSemanticsNodes().size == 2
        }
    }

    @Test fun selectingTwoFilesSendsOneBatchToTheChosenConversation() {
        seed()
        show(fromDrawer = true)
        compose.onNodeWithTag("file-library-select").performClick()
        compose.onAllNodesWithTag("file-library-row")[0].performClick()
        compose.onAllNodesWithTag("file-library-row")[1].performClick()
        compose.onNodeWithTag("file-library-selected-count").assertTextEquals("\u5df2\u9009 2 \u4e2a")
        compose.onNodeWithTag("file-library-add-selected").assertIsEnabled().performClick()
        compose.onNode(hasText("A conversation") and hasAnyAncestor(isDialog())).performClick()
        compose.waitForIdle()
        assertEquals(listOf("a"), added)
        assertEquals(1, batches.size)
        assertEquals("a", batches.single().first)
        assertEquals(2, batches.single().second.size)
    }

    @Test fun selectAllTogglesVisibleRowsAndCancelLeavesSelection() {
        seed()
        show(fromDrawer = true)
        compose.onNodeWithTag("file-library-select").performClick()
        compose.onNodeWithTag("file-library-selected-count").assertTextEquals("\u9009\u62e9\u6587\u4ef6")
        compose.onNodeWithTag("file-library-add-selected").assertIsNotEnabled()
        compose.onNodeWithTag("file-library-select-all").performClick()
        compose.onNodeWithTag("file-library-selected-count").assertTextEquals("\u5df2\u9009 2 \u4e2a")
        compose.onNodeWithTag("file-library-select-all").performClick()
        compose.onNodeWithTag("file-library-selected-count").assertTextEquals("\u9009\u62e9\u6587\u4ef6")
        compose.onNodeWithTag("file-library-select-cancel").performClick()
        compose.onNodeWithTag("file-library-select-bar").assertDoesNotExist()
        compose.onNodeWithTag("file-library-select").assertExists()
    }

    @Test fun typeFilterLimitsVisibleRowsAndSelectAll() {
        store.append("a", Turn(
            AttachmentLines.compose("look", listOf("/workspace/photo.JPG" to "1 B", "/workspace/report.pdf" to "2 B")),
            "", "succeeded",
        ))
        show(fromDrawer = false)
        compose.onNodeWithTag("file-library-type-filter").performClick()
        compose.onNodeWithText("\u56fe\u7247").performClick()
        compose.onNodeWithText("photo.JPG").assertIsDisplayed()
        compose.onNodeWithText("report.pdf").assertDoesNotExist()

        compose.onNodeWithTag("file-library-select").performClick()
        compose.onNodeWithTag("file-library-select-all").performClick()
        compose.onNodeWithTag("file-library-selected-count").assertTextEquals("\u5df2\u9009 1 \u4e2a")
        compose.onNodeWithTag("file-library-share-selected").performClick()
        compose.waitForIdle()
        assertEquals(listOf(LibraryFileHandle.Workspace("a", "/workspace/photo.JPG")), shares.single())
    }

    @Test fun addingFromConversationUsesInitialConversationWithoutPicker() {
        seed()
        show(fromDrawer = false)
        compose.onNodeWithTag("file-library-select").performClick()
        compose.onAllNodesWithTag("file-library-row")[0].performClick()
        compose.onNodeWithTag("file-library-add-selected").performClick()
        compose.waitForIdle()
        assertEquals(listOf("a"), added)
        assertEquals(1, batches.size)
        assertEquals("a", batches.single().first)
    }

    @Test fun sharingSelectedFilesSendsOneBatchAndKeepsSelection() {
        seed()
        show(fromDrawer = true)
        compose.onNodeWithTag("file-library-select").performClick()
        compose.onAllNodesWithTag("file-library-row")[0].performClick()
        compose.onAllNodesWithTag("file-library-row")[1].performClick()
        compose.onNodeWithTag("file-library-share-selected").assertIsEnabled().performClick()
        compose.waitForIdle()
        assertEquals(1, shares.size)
        assertEquals(2, shares.single().size)
        assertEquals(0, added.size)
        compose.onNodeWithTag("file-library-selected-count").assertTextEquals("\u5df2\u9009 2 \u4e2a")
    }

    @Test fun sharePartialFailureShowsSummaryAndSkippedNames() {
        seed()
        shareOutcome = LibraryShareOutcome(1, listOf("b.txt"))
        show(fromDrawer = true)
        compose.onNodeWithTag("file-library-select").performClick()
        compose.onAllNodesWithTag("file-library-row")[0].performClick()
        compose.onAllNodesWithTag("file-library-row")[1].performClick()
        compose.onNodeWithTag("file-library-share-selected").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("\u5df2\u5206\u4eab 1 \u4e2a · \u672a\u80fd\u5206\u4eab 1 \u4e2a").assertExists()
        compose.onNodeWithText("\u672a\u80fd\u5206\u4eab\uff1ab.txt").assertExists()
    }
}
