package com.orbit.assistant.ui

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.orbit.assistant.ChineseUi
import com.orbit.assistant.chat.ConversationStore
import com.orbit.assistant.chat.DeleteImpact
import com.orbit.assistant.chat.ProjectDeleteImpact
import com.orbit.assistant.chat.ProjectStore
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
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID
import com.orbit.assistant.chat.ui.ChatScreen
import com.orbit.assistant.chat.ui.ChatViewModel
import com.orbit.assistant.chat.ui.ChatWithDrawer
import com.orbit.assistant.chat.ui.TaskActions

/**
 * \u4fa7\u680f\u9879\u76ee\u5206\u7ec4 UI \u6d4b\u8bd5:\u65b0\u5efa\u9879\u76ee\u5e76\u5728\u5176\u4e2d\u53d1\u8d77\u5bf9\u8bdd\u3001\u804a\u5929\u9875\u9876\u90e8\u663e\u793a\u9879\u76ee\u80f6\u56ca\u3001
 * \u6298\u53e0/\u5c55\u5f00\u9879\u76ee\u3001\u91cd\u547d\u540d\u9879\u76ee\u3001\u4ee5\u53ca\u5220\u9664\u9879\u76ee\u65f6\u6e05\u7406\u6210\u5458\u5bf9\u8bdd\u5e76\u4fdd\u7559\u72ec\u7acb\u5bf9\u8bdd\u3002
 */
@RunWith(AndroidJUnit4::class)
class ProjectDrawerUiTest {
    @get:Rule(order = Int.MIN_VALUE) val chinese = ChineseUi()

    @get:Rule val compose = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val store = ConversationStore(File(context.cacheDir, "project-drawer-chat-" + UUID.randomUUID()))
    private val projects = ProjectStore(File(context.cacheDir, "project-drawer-proj-" + UUID.randomUUID()))
    private val recommendations = RecommendedTaskStore(File(context.cacheDir, "recommendations-" + UUID.randomUUID())).also {
        it.ensureLoaded { emptyList() }
    }
    private val removedProjects = mutableListOf<String>()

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
        projectImpact: ProjectDeleteImpact = ProjectDeleteImpact(conversations = 0, runningTasks = 0, schedules = 0),
        parallel: Boolean = false,
    ) = ChatViewModel(
        CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
        MutableStateFlow(TaskState.Idle),
        MutableStateFlow(Takeover.Stage.None),
        actions,
        store,
        deletionImpact = { DeleteImpact(runningTask = false, schedules = 0) },
        removeConversation = { store.delete(it) },
        branchTitle = { "$it · \u5206\u652f" },
        parallelFlag = { parallel },
        sandboxReady = MutableStateFlow(false),
        io = Dispatchers.Main.immediate,
        projectStore = projects,
        projectDeletionImpact = { projectImpact },
        removeProject = { id ->
            removedProjects += id
            store.list(includeArchived = true).filter { it.projectId == id }.forEach { store.delete(it.id) }
            projects.delete(id)
        },
    )

    private fun show(vm: ChatViewModel, drawerOpen: Boolean) {
        compose.setContent {
            ChatWithDrawer(
                vm, Prerequisites.Check(emptyList()), reduceMotion = true,
                conversations = { store.list(includeArchived = true) }, conversationChanges = store.changes, conversationTitle = store::title,
                onSettings = {}, reopen = drawerOpen,
            ) { open ->
                ChatScreen(
                    vm, Prerequisites.Check(emptyList()), MutableStateFlow(null), MutableStateFlow(false),
                    reduceMotion = true, onOpenDrawer = open, openSettings = {}, recommendations = recommendations,
                )
            }
        }
        compose.waitForIdle()
    }

    @Test fun createProjectShowsPillAndSupportsQuickNewChatFromHeader() {
        val vm = vm(parallel = true)
        show(vm, drawerOpen = true)

        compose.onNodeWithTag("drawer-new-project").performClick()
        compose.onNodeWithTag("project-name-field").performTextReplacement("Orbit \u7814\u53d1")
        compose.onNodeWithTag("confirm-create-project").performClick()
        compose.waitForIdle()

        val created = projects.projects.value.single()
        assertEquals("Orbit \u7814\u53d1", created.name)
        assertEquals(created.id, vm.ui.value.projectId)
        compose.onNode(hasText("Orbit \u7814\u53d1") and hasAnyAncestor(hasTestTag("chat-project-pill"))).assertIsDisplayed()

        compose.onNodeWithContentDescription("\u83dc\u5355").performClick()
        compose.onNode(hasTestTag("project-header") and hasText("Orbit \u7814\u53d1")).assertExists()
        compose.onNode(hasTestTag("project-new-chat") and hasAnyAncestor(hasTestTag("drawer"))).performClick()
        compose.waitForIdle()

        assertEquals(created.id, vm.ui.value.projectId)
        compose.onNode(hasText("Orbit \u7814\u53d1") and hasAnyAncestor(hasTestTag("chat-project-pill"))).assertIsDisplayed()
    }

    @Test fun collapseRenameAndDeleteProjectRemoveMembersOnly() {
        val existing = projects.create("\u5ba2\u6237\u7aef").getOrThrow()
        store.append("c1", Turn("\u67b6\u6784\u8ba8\u8bba", "\u597d", "succeeded"))
        store.setTitle("c1", "\u67b6\u6784\u8ba8\u8bba")
        store.setProject("c1", existing.id)
        store.append("c2", Turn("\u6210\u5458\u804a\u5929", "\u597d", "succeeded"))
        store.setTitle("c2", "\u6210\u5458\u804a\u5929")
        store.setProject("c2", existing.id)
        store.append("c3", Turn("\u72ec\u7acb\u5bf9\u8bdd", "\u597d", "succeeded"))
        store.setTitle("c3", "\u72ec\u7acb\u5bf9\u8bdd")

        val vm = vm(projectImpact = ProjectDeleteImpact(conversations = 2, runningTasks = 1, schedules = 2))
        show(vm, drawerOpen = true)

        // \u5c55\u5f00/\u6536\u8d77\u9879\u76ee\u4f1a\u9690\u85cf\u548c\u91cd\u65b0\u663e\u793a\u6210\u5458\u5bf9\u8bdd
        compose.onNode(hasTestTag("conversation-row") and hasText("\u6210\u5458\u804a\u5929")).assertExists()
        compose.onNode(hasTestTag("project-header") and hasText("\u5ba2\u6237\u7aef")).performClick()
        compose.waitForIdle()
        assertEquals(0, compose.onAllNodesWithText("\u6210\u5458\u804a\u5929").fetchSemanticsNodes().size)
        compose.onNode(hasTestTag("project-header") and hasText("\u5ba2\u6237\u7aef")).performClick()
        compose.waitForIdle()
        compose.onNode(hasTestTag("conversation-row") and hasText("\u6210\u5458\u804a\u5929")).assertExists()

        // \u957f\u6309\u9879\u76ee\u5934\u91cd\u547d\u540d\u4e3a\u300c\u7aef\u4fa7\u5185\u6838\u300d
        compose.onNode(hasTestTag("project-header") and hasText("\u5ba2\u6237\u7aef")).performTouchInput { longClick() }
        compose.onNodeWithTag("project-menu-rename").performClick()
        compose.onNodeWithTag("project-name-field").performTextReplacement("\u7aef\u4fa7\u5185\u6838")
        compose.onNodeWithTag("confirm-rename-project").performClick()
        compose.waitForIdle()
        compose.onNode(hasTestTag("project-header") and hasText("\u7aef\u4fa7\u5185\u6838")).assertExists()

        // \u957f\u6309\u9879\u76ee\u5934\u5220\u9664\u9879\u76ee:\u786e\u8ba4\u5f39\u7a97\u5199\u660e\u5f71\u54cd\u5e76\u4fdd\u7559\u539f\u6709\u5bf9\u8bdd
        compose.onNode(hasTestTag("project-header") and hasText("\u7aef\u4fa7\u5185\u6838")).performTouchInput { longClick() }
        compose.onNodeWithTag("project-menu-delete").performClick()
        compose.onNodeWithTag("delete-project-body").assertExists()
        val body = compose.onNodeWithTag("delete-project-body").fetchSemanticsNode().config
            .getOrNull(SemanticsProperties.Text)?.joinToString { it.text }.orEmpty()
        assertTrue(body, "\u7aef\u4fa7\u5185\u6838" in body && "\u505c\u6b62" in body && "2" in body)

        compose.onNodeWithTag("confirm-delete-project").performClick()
        compose.waitUntil(5_000) { existing.id in removedProjects }
        compose.waitForIdle()

        assertEquals(0, compose.onAllNodesWithText("\u7aef\u4fa7\u5185\u6838").fetchSemanticsNodes().size)
        assertEquals(0, compose.onAllNodesWithText("\u67b6\u6784\u8ba8\u8bba").fetchSemanticsNodes().size)
        assertEquals(0, compose.onAllNodesWithText("\u6210\u5458\u804a\u5929").fetchSemanticsNodes().size)
        compose.onNode(hasTestTag("conversation-row") and hasText("\u72ec\u7acb\u5bf9\u8bdd")).assertExists()
    }

    @Test fun archivedListShowsProjectNameForProjectChats() {
        val project = projects.create("\u79d1\u7814\u9879\u76ee").getOrThrow()
        store.append("c-arch", Turn("\u5f52\u6863\u6210\u5458", "\u597d", "succeeded"))
        store.setTitle("c-arch", "\u5f52\u6863\u6210\u5458")
        store.setProject("c-arch", project.id)
        store.setArchived("c-arch", true)
        store.append("c-solo", Turn("\u5f52\u6863\u72ec\u7acb", "\u597d", "succeeded"))
        store.setTitle("c-solo", "\u5f52\u6863\u72ec\u7acb")
        store.setArchived("c-solo", true)

        val vm = vm()
        show(vm, drawerOpen = true)

        compose.onNodeWithTag("drawer-archive").performClick()
        compose.waitForIdle()

        compose.onNode(hasTestTag("conversation-row") and hasText("\u5f52\u6863\u6210\u5458") and hasText("\u79d1\u7814\u9879\u76ee")).assertExists()
        compose.onNode(hasTestTag("conversation-row") and hasText("\u5f52\u6863\u72ec\u7acb")).assertExists()
    }
}
