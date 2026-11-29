package com.orbit.assistant.task.ui

import com.orbit.assistant.ChineseUi
import com.orbit.assistant.DeviceTaskState
import android.content.Context
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.orbit.assistant.OrbitApp
import com.orbit.assistant.cap.phone.a11y.DeviceSupport
import com.orbit.assistant.cap.phone.a11y.DeviceSupport.SETTINGS
import com.orbit.assistant.cap.phone.a11y.DeviceSupport.pollUntil
import com.orbit.assistant.core.agent.TaskState
import com.orbit.assistant.settings.Prerequisites
import com.orbit.assistant.task.ScriptedModel
import com.orbit.assistant.task.TaskService
import org.junit.After
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import com.orbit.assistant.task.testTasks
import com.orbit.assistant.task.TaskEnvironment
import com.orbit.assistant.ui.MainActivity

/**
 * \u771f\u673a:\u811a\u672c\u6a21\u578b\u8dd1\u4e00\u4e2a 3 \u6b65\u4efb\u52a1(\u6253\u5f00\u8bbe\u7f6e\u3001\u770b\u5c4f\u5e55\u3001\u4ea4\u7ed3\u679c),\u5728\u7ed3\u679c\u5361\u7247\u4e0a\u70b9\u300c\u67e5\u770b\u8fc7\u7a0b\u300d,
 * \u65f6\u95f4\u7ebf\u4e0a\u5e94\u6709 3 \u884c,\u70b9\u6709\u753b\u9762\u7684\u90a3\u884c\u80fd\u770b\u5230\u5f53\u65f6\u7684\u7f29\u7565\u56fe\u3002\u9700\u8981\u5185\u7f6e\u52a9\u624b\u5728\u8fd0\u884c\u3001Orbit \u65e0\u969c\u788d\u670d\u52a1\u5df2\u5f00\u542f\u3002
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class RunTimelineDeviceTest {
    @get:Rule(order = Int.MIN_VALUE) val chinese = ChineseUi()

    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val model = ScriptedModel()
    private val vm get() = (context.applicationContext as OrbitApp).chat

    @Before
    fun setUp() {
        DeviceSupport.shell()
        DeviceSupport.service()
        testTasks.modelFactory = { _, _ -> model }
        testTasks.lightModelFactory = { _, _ -> null }
        testTasks.visionModelFactory = { _, _ -> null }
        compose.runOnUiThread { vm.newConversation() }
    }

    @After
    fun tearDown() {
        TaskService.cancel(context)
        pollUntil(10_000) { DeviceTaskState.state.value.takeIf { it is TaskState.Succeeded || it is TaskState.Failed || it == TaskState.Cancelled || it == TaskState.Idle } }
        testTasks.modelFactory = TaskEnvironment.defaultModelFactory
        testTasks.lightModelFactory = TaskEnvironment.defaultLightModelFactory
        testTasks.visionModelFactory = TaskEnvironment.defaultVisionModelFactory
    }

    @Test
    fun opensFromTaskCard() {
        compose.runOnUiThread { assertTrue(vm.send("\u8bbe\u7f6e\u9996\u9875\u6709\u4ec0\u4e48", Prerequisites.Check(emptyList()))) }
        model.awaitCall()
        model.feed("phone_launch_app", """{"package":"$SETTINGS"}""", say = "\u5148\u6253\u5f00\u7cfb\u7edf\u8bbe\u7f6e")
        model.awaitCall()
        model.feed("phone_observe", say = "\u770b\u770b\u8bbe\u7f6e\u9996\u9875")
        model.awaitCall()
        model.answer("\u811a\u672c\u6f14\u793a:\u8bbe\u7f6e\u9996\u9875\u6709\u7f51\u7edc\u3001\u7535\u6c60\u7b49\u3002")
        assertNotNull(pollUntil(15_000) { DeviceTaskState.state.value as? TaskState.Succeeded })
        assertNotNull(pollUntil(15_000) { DeviceTaskState.busy.value.takeIf { !it } })

        compose.waitUntil(10_000) { compose.onAllNodesWithContentDescription("\u67e5\u770b\u8fc7\u7a0b").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithContentDescription("\u67e5\u770b\u8fc7\u7a0b").performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithText("\u7b2c 1 \u6b65").fetchSemanticsNodes().isNotEmpty() }

        compose.onNodeWithText("\u5171 3 \u6b65").assertExists()
        for (n in 1..3) compose.onNodeWithText("\u7b2c $n \u6b65").assertExists()
        compose.onNodeWithText("\u7b2c 4 \u6b65").assertDoesNotExist()
        compose.onNodeWithText("\u529e\u6210\u4e86").assertExists()

        // \u5f53\u65f6\u7684\u753b\u9762\u8ddf\u5728\u6b65\u9aa4\u91cc:\u70b9\u5f00\u300c\u770b\u770b\u8bbe\u7f6e\u9996\u9875\u300d\u90a3\u4e00\u6b65\u5c31\u663e\u793a,\u518d\u70b9\u6536\u8d77
        val shots = hasContentDescription("\u7684\u753b\u9762", substring = true)
        compose.onAllNodes(shots).fetchSemanticsNodes().let { assertTrue(it.isEmpty()) }
        compose.onNodeWithText("\u7b2c 2 \u6b65").performClick()
        compose.waitUntil(10_000) { compose.onAllNodes(shots).fetchSemanticsNodes().size == 1 }
        compose.onNodeWithText("\u7b2c 2 \u6b65").performClick()
        compose.waitUntil(10_000) { compose.onAllNodes(shots).fetchSemanticsNodes().isEmpty() }
    }
}
