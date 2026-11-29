package com.orbit.assistant.task

import org.junit.Rule
import com.orbit.assistant.ChineseUi
import com.orbit.assistant.DeviceTaskState
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.graphics.BitmapFactory
import android.os.PowerManager
import android.view.Display
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.orbit.assistant.cap.phone.a11y.DeviceSupport
import com.orbit.assistant.cap.phone.a11y.DeviceSupport.SETTINGS
import com.orbit.assistant.cap.phone.a11y.DeviceSupport.pollUntil
import com.orbit.assistant.cap.phone.a11y.DeviceSupport.sh
import com.orbit.assistant.OrbitApp
import com.orbit.assistant.core.agent.FailKind
import com.orbit.assistant.core.agent.TaskState
import com.orbit.assistant.core.model.Capabilities
import com.orbit.assistant.core.model.ChatModel
import com.orbit.assistant.core.model.Message
import com.orbit.assistant.core.model.ModelReply
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.model.StopReason
import com.orbit.assistant.core.model.ToolSpec
import com.orbit.assistant.core.personal.PersonalTask
import com.orbit.assistant.core.trigger.TriggerDefinition
import com.orbit.assistant.core.trigger.TriggerWindowState
import com.orbit.assistant.core.safety.verify.Verifier
import com.orbit.assistant.settings.FeatureFlags
import com.orbit.assistant.shell.IOrbitShell
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Ignore
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.atomic.AtomicInteger
import java.util.UUID
import kotlinx.coroutines.runBlocking

/**
 * \u771f\u673a\u6d4b\u8bd5:\u7528\u811a\u672c\u6a21\u578b\u9a71\u52a8 TaskService,\u5728\u865a\u62df\u5c4f\u4e0a\u6253\u5f00\u7cfb\u7edf\u8bbe\u7f6e,\u68c0\u9a8c\u5e38\u4eae\u3001\u9759\u97f3\u3001\u88ab\u632a\u8d70\u6682\u505c\u4e0e\u9501\u5c4f\u7b49\u5f85\u3002
 * \u9700\u8981\u5185\u7f6e\u52a9\u624b\u5728\u8fd0\u884c\u3001Orbit \u65e0\u969c\u788d\u670d\u52a1\u5df2\u5f00\u542f\u3002
 */
@RunWith(AndroidJUnit4::class)
class TaskServiceTest {
    @get:Rule(order = Int.MIN_VALUE) val chinese = ChineseUi()

    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var shell: IOrbitShell
    /**
     * \u6bcf\u4e2a\u4efb\u52a1\u4e00\u4e2a\u811a\u672c\u6a21\u578b:\u6a21\u578b\u7684\u8c03\u7528\u7f16\u53f7\u3001\u6838\u67e5\u6b21\u6570\u5404\u4efb\u52a1\u5206\u5f00\u6570\u3002\u5171\u7528\u4e00\u4e2a\u65f6,\u4e0a\u4e00\u4e2a\u4efb\u52a1\u6ca1\u53d6\u8d70\u7684\u8c03\u7528
     * (\u6838\u67e5\u3001\u6536\u5c3e)\u4f1a\u88ab\u4e0b\u4e00\u4e2a\u4efb\u52a1\u7684\u7b49\u5f85\u53d6\u5230,\u6d4b\u8bd5\u5c31\u8dd1\u5230\u4e86\u4efb\u52a1\u524d\u9762\u3002
     * \u4e00\u4e2a\u4efb\u52a1\u91cc\u5411\u5de5\u5382\u8981\u6a21\u578b\u7684\u4e0d\u6b62\u4efb\u52a1\u672c\u8eab:\u65b0\u5bf9\u8bdd\u8d77\u6807\u9898\u3001\u505c\u6b62\u540e\u5199\u4ea4\u4ee3\u4e5f\u5404\u8981\u4e00\u6b21,\u800c\u4e14\u548c\u4efb\u52a1\u5e76\u53d1,
     * \u8c01\u5148\u8981\u5230\u8bf4\u4e0d\u51c6\u3002\u6240\u4ee5\u5de5\u5382\u4e0d\u6309\u300c\u7b2c\u51e0\u6b21\u88ab\u8981\u300d\u53d1\u6a21\u578b,\u4e00\u5f8b\u7ed9\u6700\u8fd1\u5f00\u59cb\u7684\u90a3\u4e2a\u4efb\u52a1\u7684\u6a21\u578b(\u89c1 [model])\u3002
     */
    private val models = List(MAX_TASKS) { ScriptedModel() }
    /** \u5de5\u5382\u5728\u4efb\u52a1\u670d\u52a1\u7684\u7ebf\u7a0b\u4e0a\u8bfb\u5b83\u3002 */
    @Volatile private var started = 0
    /** \u6700\u8fd1\u4e00\u6b21 [start] \u5f00\u59cb\u7684\u90a3\u4e2a\u4efb\u52a1\u7684\u6a21\u578b(\u8fd8\u6ca1\u5f00\u59cb\u4efb\u52a1\u65f6\u662f\u7b2c\u4e00\u4e2a\u4efb\u52a1\u8981\u7528\u7684)\u3002 */
    private val model: ScriptedModel get() = models[maxOf(0, started - 1)]

    private fun start(goal: String) {
        started++
        TaskService.start(context, goal)
    }
    private var settingsTask = -1
    private lateinit var priorAudio: String

    @Before
    fun setUp() {
        shell = DeviceSupport.shell()
        DeviceSupport.service()
        sh("pm grant ${context.packageName} android.permission.POST_NOTIFICATIONS")
        priorAudio = shell.getAudioMode(SETTINGS)!!
        // \u8fd9\u91cc\u7684\u4efb\u52a1\u90fd\u4ece\u754c\u9762\u53d1\u8d77,\u63d0\u8bae\u7b2c\u4e00\u4e2a\u5de5\u5177\u8c03\u7528\u65f6\u4f1a\u53e6\u95ee\u4e00\u6b21\u610f\u56fe;\u4e00\u5f8b\u7b54\u300c\u8981\u64cd\u4f5c\u300d,\u4e0d\u5360\u811a\u672c
        models.forEach { it.intent = "ACT" }
        testTasks.modelFactory = { _, _ -> model }
        testTasks.lightModelFactory = { _, _ -> null }
        testTasks.visionModelFactory = { _, _ -> null }
    }

    @After
    fun tearDown() {
        TaskService.cancel(context)
        pollUntil(10_000) { DeviceTaskState.state.value.takeIf { !it.running() } }
        pollUntil(10_000) { DeviceTaskState.busy.value.takeIf { !it } }
        // \u6d4b\u8bd5\u4e2d\u9014\u5931\u8d25\u65f6\u8bbe\u7f6e\u53ef\u80fd\u8fd8\u7559\u5728\u4e3b\u5c4f:\u53ea\u7ed3\u675f\u8fd9\u4e2a\u6d4b\u8bd5\u81ea\u5df1\u632a\u8fc7\u53bb\u7684\u4efb\u52a1
        if (settingsTask >= 0 && shell.topTaskId(Display.DEFAULT_DISPLAY) == settingsTask) sh("am force-stop $SETTINGS")
        testTasks.modelFactory = TaskEnvironment.defaultModelFactory
        testTasks.lightModelFactory = TaskEnvironment.defaultLightModelFactory
        testTasks.visionModelFactory = TaskEnvironment.defaultVisionModelFactory
    }

    private fun TaskState.running() = this !is TaskState.Succeeded && this !is TaskState.Failed && this !is TaskState.Cancelled

    /** \u5f00\u4efb\u52a1\u5e76\u8ba9\u5b83\u5728\u865a\u62df\u5c4f\u4e0a\u6253\u5f00\u8bbe\u7f6e,\u8fd4\u56de\u865a\u62df\u5c4f\u7f16\u53f7;\u6b64\u65f6\u6a21\u578b\u6b63\u7b49\u7740\u7b2c\u4e8c\u6b65\u3002 */
    private fun startWithSettingsOpen(): Int {
        start("\u6d4b\u8bd5\u4efb\u52a1")
        assertEquals(1, model.awaitCall().number)
        model.feed("phone_launch_app", """{"package":"$SETTINGS"}""")
        assertEquals(2, model.awaitCall().number)
        val displayId = testTasks.agentDisplayId.value
        assertTrue(displayId > 0)
        settingsTask = shell.topTaskId(displayId)
        assertTrue(settingsTask >= 0)
        return displayId
    }

    /** \u4ea4\u51fa\u4e00\u4e2a\u4e0d\u5e26\u53ef\u6838\u5bf9\u503c\u7684\u56de\u7b54,\u7b49\u4efb\u52a1\u7ed3\u675f:\u5b57\u9762\u6838\u5bf9\u6ca1\u6709\u8981\u5bf9\u7684,\u4e0d\u53e6\u8bf7\u6838\u67e5,\u7ed3\u5c40\u662f\u529e\u6210\u3002[appOpened] \u53ea\u4e3a\u8c03\u7528\u5904\u8bfb\u8d77\u6765\u6e05\u695a\u3002 */
    private fun finishAndAwait(@Suppress("UNUSED_PARAMETER") appOpened: Boolean = true) {
        model.answer("done")
        val end = pollUntil(15_000) { DeviceTaskState.state.value.takeIf { !it.running() } }
        assertTrue("$end", end is TaskState.Succeeded && end.answer == "done" && !end.doubtful)
        // \u72b6\u6001\u5148\u4e00\u6b65\u53d8\u6210\u7ed3\u675f,\u6062\u590d\u58f0\u97f3\u7b49\u6536\u5c3e\u505a\u5b8c\u540e busy \u624d\u53d8\u56de false
        pollUntil(10_000) { DeviceTaskState.busy.value.takeIf { !it } }
    }

    private fun awaitState(predicate: (TaskState) -> Boolean): TaskState =
        pollUntil(10_000) { DeviceTaskState.state.value.takeIf(predicate) } ?: error("state never matched: ${DeviceTaskState.state.value}")

    private fun orbitScreenLock(): String? =
        sh("dumpsys power").lines().map { it.trim() }.firstOrNull { "'Orbit:task'" in it }

    /**
     * \u4ea7\u54c1\u8def\u5f84\u4e0a\u56de\u7b54\u4e0d\u53e6\u8bf7\u6838\u67e5(\u4efb\u52a1\u4ee5 reviewFinalAnswer = false \u8fd0\u884c):\u6a21\u578b\u7ed9\u7684\u56de\u7b54\u539f\u6837\u4ea4\u51fa,\u7ed3\u5c40\u662f\u529e\u6210\u3001\u672a\u7ecf\u6838\u67e5;
     * \u4e3b\u6a21\u578b\u548c\u8f7b\u91cf\u6a21\u578b\u90fd\u6536\u4e0d\u5230\u6838\u67e5\u8bf7\u6c42\u3002\u6838\u67e5\u672c\u8eab\u7684\u89c4\u5219\u7531\u6838\u5fc3\u7684\u5355\u5143\u6d4b\u8bd5\u7ba1\u3002
     */
    @Test
    fun answerHandedOverWithoutReview() {
        val lightChecks = AtomicInteger()
        testTasks.lightModelFactory = { _, _ ->
            object : ChatModel {
                override val capabilities = Capabilities(toolCalls = false, vision = false, contextTokens = 8_000, reasoning = false)
                override suspend fun complete(system: String, messages: List<Message>, tools: List<ToolSpec>): ModelReply {
                    // \u914d\u4e86\u8f7b\u91cf\u6a21\u578b\u65f6,\u5224\u610f\u56fe\u3001\u8d77\u6807\u9898\u5148\u95ee\u5b83;\u522b\u7684\u53ea\u53ef\u80fd\u662f\u6838\u67e5,\u6570\u4e0b\u6765
                    if (system == INTENT) return ModelReply(listOf(Part.Text("ACT")), StopReason.EndTurn, null)
                    if (system == TITLE) return ModelReply(listOf(Part.Text("\u6d4b\u8bd5\u5bf9\u8bdd")), StopReason.EndTurn, null)
                    if (system == Verifier.PROMPT) lightChecks.incrementAndGet()
                    return ModelReply(listOf(Part.Text(ScriptedModel.CANNOT_VERIFY)), StopReason.EndTurn, null)
                }
            }
        }
        model.verdict = ScriptedModel.CANNOT_VERIFY
        start("\u6d4b\u8bd5\u4efb\u52a1")
        assertEquals(1, model.awaitCall().number)
        model.feed("phone_observe")
        assertEquals(2, model.awaitCall().number)
        model.answer("\u7535\u91cf\u662f 9731 \u6beb\u5b89\u65f6")
        val end = pollUntil(15_000) { DeviceTaskState.state.value.takeIf { !it.running() } }
        assertTrue("$end", end is TaskState.Succeeded && end.answer == "\u7535\u91cf\u662f 9731 \u6beb\u5b89\u65f6" && !end.reviewed && end.unconfirmed.isEmpty())
        assertEquals(0, lightChecks.get())
        assertEquals(0, model.verifierRequests.get())
        pollUntil(10_000) { DeviceTaskState.busy.value.takeIf { !it } }
    }

    /** \u4e0d\u6253\u5f00 App \u7684\u4efb\u52a1\u4e0d\u5efa\u865a\u62df\u5c4f:\u8bfb\u5c4f\u662f\u7a7a\u5c4f\u5e76\u63d0\u793a\u5148 phone_launch_app,\u5199\u64cd\u4f5c\u5931\u8d25 no_app_open,\u6ca1\u6709\u753b\u9762\u3002 */
    @Test
    fun noDisplayUntilLaunchApp() {
        start("\u4f60\u597d")
        assertEquals(1, model.awaitCall().number)
        model.feed("phone_observe")
        val second = model.awaitCall()
        assertTrue(second.messages.last().toString(), "Start with phone_launch_app" in second.messages.last().toString())
        model.feed("phone_tap", """{"x":500,"y":500}""")
        val third = model.awaitCall()
        assertTrue(third.messages.last().toString(), "no_app_open" in third.messages.last().toString())
        assertEquals(-1, testTasks.agentDisplayId.value)
        assertEquals(null, DeviceTaskState.frames.value)
        assertEquals(null, DeviceTaskState.runs.value.single().phoneFrames.value)
        finishAndAwait(appOpened = false)
        assertEquals(-1, testTasks.agentDisplayId.value)

        // \u7b2c\u4e00\u6b21 phone_launch_app \u624d\u5efa\u5c4f,\u800c\u4e14\u53ea\u5efa\u4e00\u5757\u3002\u7b2c\u4e8c\u4e2a\u4efb\u52a1\u6709\u5b83\u81ea\u5df1\u7684\u811a\u672c\u6a21\u578b,\u8c03\u7528\u4ece 1 \u6570\u8d77
        start("\u6d4b\u8bd5\u4efb\u52a1")
        assertEquals(1, model.awaitCall().number)
        assertEquals(-1, testTasks.agentDisplayId.value)
        model.feed("phone_launch_app", """{"package":"$SETTINGS"}""")
        assertEquals(2, model.awaitCall().number)
        val first = testTasks.agentDisplayId.value
        assertTrue(first > 0)
        settingsTask = shell.topTaskId(first)
        model.feed("phone_launch_app", """{"package":"$SETTINGS"}""")
        assertEquals(3, model.awaitCall().number)
        assertEquals(first, testTasks.agentDisplayId.value)
        assertNotNull(pollUntil(5_000) { DeviceTaskState.frames.value })
        val run = DeviceTaskState.runs.value.single()
        assertNotNull(pollUntil(5_000) { run.phoneFrames.value })
        finishAndAwait()
        assertEquals(-1, testTasks.agentDisplayId.value)
        assertEquals(null, run.phoneFrames.value)
    }

    @Test
    fun personalReplayKeepsAFrameFromTheTaskDisplay() {
        val personal = (context.applicationContext as OrbitApp).personal
        val id = UUID.randomUUID().toString()
        val task = PersonalTask(id, id, "\u6253\u5f00\u8bbe\u7f6e", "\u6253\u5f00\u8bbe\u7f6e", "test", System.currentTimeMillis())
        personal.store.update { it.copy(tasks = it.tasks + task) }
        try {
            started++
            TaskService.start(context, task.goal, task.conversationId)
            assertEquals(1, model.awaitCall().number)
            model.feed("phone_launch_app", """{"package":"$SETTINGS"}""")
            assertEquals(2, model.awaitCall().number)
            val replay = pollUntil(8_000) { runBlocking { personal.replayFrames(id).firstOrNull() } }
            assertNotNull(replay)
            requireNotNull(BitmapFactory.decodeFile(replay!!.file.path)).recycle()
            finishAndAwait()
            assertTrue(replay.file.isFile)
        } finally {
            personal.store.update {
                it.copy(tasks = it.tasks.filterNot { t -> t.id == id }, messages = it.messages.filterNot { m -> m.taskId == id })
            }
        }
    }

    @Test
    fun openingSameAppPauses() {
        val displayId = startWithSettingsOpen()
        // \u9759\u97f3\u5728\u65c1\u8def\u534f\u7a0b\u91cc\u8ddf\u7740\u6253\u5f00\u7684 App \u505a,\u7a0d\u7b49
        assertEquals("ignore", pollUntil(5_000) { shell.getAudioMode(SETTINGS)?.takeIf { it == "ignore" } } ?: shell.getAudioMode(SETTINGS))

        // \u6a21\u62df\u7528\u6237\u5728\u4e3b\u5c4f\u6253\u5f00\u4e86\u540c\u4e00\u4e2a App:\u4efb\u52a1\u88ab\u632a\u5230\u4e3b\u5c4f
        assertTrue(shell.moveTask(settingsTask, Display.DEFAULT_DISPLAY))
        // \u6a21\u578b\u8fd8\u5728\u300c\u63a8\u7406\u300d(\u6ca1\u8d70\u5230 gate)\u65f6\u5c31\u5e94\u7acb\u5373\u663e\u793a\u6682\u505c
        assertEquals(TaskState.Held(TaskGate.paused(TaskGate.MOVED_AWAY)), awaitState { it is TaskState.Held })
        model.feed("phone_back")
        assertEquals(TaskState.Held(TaskGate.paused(TaskGate.MOVED_AWAY)), awaitState { it is TaskState.Held })
        // \u6682\u505c\u671f\u95f4\u4e0d\u81ea\u52a8\u632a\u56de
        Thread.sleep(1_500)
        assertEquals(settingsTask, shell.topTaskId(Display.DEFAULT_DISPLAY))

        TaskService.resume(context)
        assertEquals(3, model.awaitCall().number)
        assertEquals(settingsTask, pollUntil(5_000) { shell.topTaskId(displayId).takeIf { it == settingsTask } })
        assertTrue(shell.topTaskId(Display.DEFAULT_DISPLAY) != settingsTask)

        finishAndAwait()
        assertEquals(priorAudio, shell.getAudioMode(SETTINGS))
    }

    /**
     * \u53ea\u770b dumpsys power,\u4e0d\u6539\u4efb\u4f55\u5168\u5c40\u8bbe\u7f6e:\u4e34\u65f6\u5173\u6389\u300c\u63d2 USB \u5e38\u4eae\u300d\u53bb\u7b49\u771f\u5b9e\u7184\u5c4f\u8d85\u65f6,
     * \u5728\u4e0a\u6b21\u7528\u6237\u64cd\u4f5c\u5df2\u4e45\u65f6\u4f1a\u8ba9\u4e3b\u5c4f\u7acb\u523b\u7184\u706d\u5e76\u4e0a\u9501(\u5b9e\u6d4b\u8e29\u8fc7),\u65e0\u4eba\u503c\u5b88\u65f6\u4e0d\u53ef\u63a5\u53d7\u3002
     * \u9501\u88ab\u7cfb\u7edf\u7981\u7528(\u4f8b\u5982\u540e\u53f0\u9650\u5236)\u65f6 dumpsys \u4f1a\u6807 DISABLED,\u8fd9\u91cc\u4e00\u5e76\u6392\u9664\u3002
     */
    @Test
    fun keepsScreenOnDuringTask() {
        startWithSettingsOpen()
        val line = orbitScreenLock()
        assertNotNull("Orbit holds no screen wake lock while running", line)
        // \u6709\u7684\u7cfb\u7edf\u5728\u7c7b\u578b\u524d\u52a0\u9501\u5bf9\u8c61\u7f16\u53f7(mLock:<id>),\u53ea\u8ba4\u7c7b\u578b\u5b57\u6837
        // \u53ea\u4fdd\u6301\u4eae\u5c4f\u3001\u5141\u8bb8\u7cfb\u7edf\u8c03\u6697,\u4e0d\u9501\u5728\u5168\u4eae
        assertTrue(line!!, "SCREEN_DIM_WAKE_LOCK" in line)
        assertFalse(line, "DISABLED" in line)
        val summary = sh("dumpsys power").lines().map { it.trim() }.first { it.startsWith("mWakeLockSummary=") }
        // \u6458\u8981\u662f\u4f4d\u63a9\u7801(0x..),AOSP \u7684 WAKE_LOCK_SCREEN_DIM = 1 shl 2;\u90e8\u5206\u7248\u672c\u6253\u5370\u6210\u6587\u5b57
        val bits = Regex("0x([0-9a-fA-F]+)").find(summary)?.groupValues?.get(1)?.toInt(16)
        assertTrue(summary, if (bits != null) bits and (1 shl 2) != 0 else "SCREEN_DIM" in summary)

        finishAndAwait()
        val released = pollUntil(3_000) { if (orbitScreenLock() == null) true else null }
        assertTrue("screen wake lock still held after the task: ${orbitScreenLock()}", released == true)
    }

    /** \u7b2c\u4e00\u6b65\u4e4b\u524d\u7684\u51c6\u5907(\u5f00\u6a21\u578b\u3001\u8bfb\u77e5\u8bc6\u3001\u9009\u8def\u7ebf)\u4e5f\u7b97\u5728\u8dd1:\u6a21\u578b\u8fd8\u6ca1\u5f00\u51fa\u6765\u65f6\u5c4f\u5e55\u9501\u5c31\u5df2\u62ff\u4e0a\u3002 */
    @Test
    fun keepsScreenOnWhilePreparing() {
        val opening = java.util.concurrent.CountDownLatch(1)
        testTasks.modelFactory = { _, _ -> opening.await(); model }
        start("\u6d4b\u8bd5\u4efb\u52a1")
        val held = pollUntil(5_000) { orbitScreenLock() }
        opening.countDown()
        assertNotNull("Orbit holds no screen wake lock while preparing", held)
        assertEquals(1, model.awaitCall().number)
        finishAndAwait()
    }

    /**
     * \u505c\u6b62:\u754c\u9762\u5f53\u573a\u662f\u5df2\u505c\u6b62,\u968f\u540e\u8865\u4e0a\u4e00\u6bb5\u4ea4\u4ee3\u5f53\u4f5c\u8fd9\u4e00\u8f6e\u7684\u56de\u7b54(\u7ed3\u5c40\u7167\u65e7\u662f\u53d6\u6d88)\u3002\u4ea4\u4ee3\u8bf7\u8f7b\u91cf\u6a21\u578b\u5199,\u4e0d\u7ed9\u5de5\u5177;
     * \u8f7b\u91cf\u6a21\u578b\u51fa\u9519\u65f6\u6362\u4e3b\u6a21\u578b,\u4e3b\u6a21\u578b\u4e5f\u5199\u4e0d\u51fa\u5c31\u6309\u8bb0\u5f55\u76f4\u63a5\u62fc\u3002
     */
    @Test
    fun stopLeavesASummaryAsTheAnswer() {
        val asked = AtomicInteger()
        val gate = java.util.concurrent.CountDownLatch(1)
        testTasks.lightModelFactory = { _, _ ->
            object : ChatModel {
                override val capabilities = Capabilities(toolCalls = false, vision = false, contextTokens = 8_000, reasoning = false)
                override suspend fun complete(system: String, messages: List<Message>, tools: List<ToolSpec>): ModelReply {
                    // \u5f00\u5c40\u5224\u610f\u56fe\u7684\u90a3\u4e00\u95ee\u7b54\u300c\u8981\u64cd\u4f5c\u300d,\u522b\u7684\u8f7b\u91cf\u8c03\u7528\u53ea\u6709\u5199\u4ea4\u4ee3\u8fd9\u4e00\u6b21
                    if (system == INTENT) return ModelReply(listOf(Part.Text("ACT")), StopReason.EndTurn, null)
                    if (system != SUMMARY) throw IllegalStateException("not for this test")
                    assertTrue(tools.isEmpty())
                    asked.incrementAndGet()
                    // \u4ea4\u4ee3\u5148\u522b\u5199\u5b8c:\u770b\u5f97\u5230\u300c\u6b63\u5728\u6574\u7406\u300d
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { gate.await(10, java.util.concurrent.TimeUnit.SECONDS) }
                    return ModelReply(listOf(Part.Text("\u505c\u6b62\u524d\u6253\u5f00\u4e86\u8bbe\u7f6e,\u8fd8\u6ca1\u770b\u4efb\u4f55\u9875\u9762\u3002")), StopReason.EndTurn, null)
                }
            }
        }
        startWithSettingsOpen()
        val conversation = DeviceTaskState.conversationId.value!!
        TaskService.cancel(context)
        assertEquals(TaskState.Cancelled, awaitState { !it.running() })
        val runId = pollUntil(5_000) { DeviceTaskState.endedRunIds.value[conversation] }!!
        assertTrue(runId in pollUntil(5_000) { DeviceTaskState.summarizing.value.takeIf { runId in it } }.orEmpty())
        val store = com.orbit.assistant.chat.ConversationStore.shared(context)
        // \u5148\u8bb0\u4e0b\u300c\u5df2\u53d6\u6d88\u300d,\u505c\u6b62\u4e0d\u7b49\u4ea4\u4ee3
        val placeholder = pollUntil(5_000) { store.turns(conversation).lastOrNull { it.runId == runId } }!!
        assertEquals("cancelled" to "\u5df2\u53d6\u6d88", placeholder.status to placeholder.outcome)
        gate.countDown()
        val turn = pollUntil(15_000) { store.turns(conversation).lastOrNull { it.runId == runId && it.outcome != "\u5df2\u53d6\u6d88" } }!!
        assertEquals("\u505c\u6b62\u524d\u6253\u5f00\u4e86\u8bbe\u7f6e,\u8fd8\u6ca1\u770b\u4efb\u4f55\u9875\u9762\u3002", turn.outcome)
        assertEquals("cancelled", turn.status)
        assertEquals(1, asked.get())
        assertNotNull(pollUntil(5_000) { DeviceTaskState.summarizing.value.takeIf { runId !in it } })
        pollUntil(10_000) { DeviceTaskState.busy.value.takeIf { !it } }

        // \u8f7b\u91cf\u6a21\u578b\u51fa\u9519\u3001\u4e3b\u6a21\u578b\u4ea4\u767d\u5377:\u6309\u8bb0\u5f55\u76f4\u63a5\u62fc
        testTasks.lightModelFactory = { _, _ ->
            object : ChatModel {
                override val capabilities = Capabilities(toolCalls = false, vision = false, contextTokens = 8_000, reasoning = false)
                override suspend fun complete(system: String, messages: List<Message>, tools: List<ToolSpec>): ModelReply =
                    if (system == INTENT) ModelReply(listOf(Part.Text("ACT")), StopReason.EndTurn, null) else throw IllegalStateException("down")
            }
        }
        startWithSettingsOpen()
        val second = DeviceTaskState.conversationId.value!!
        val secondRun = pollUntil(5_000) { DeviceTaskState.run(second)?.runId?.value }!!
        TaskService.cancel(context)
        assertEquals(TaskState.Cancelled, awaitState { !it.running() })
        val plain = pollUntil(20_000) { store.turns(second).lastOrNull { it.runId == secondRun && it.outcome != "\u5df2\u53d6\u6d88" } }!!
        assertTrue(plain.outcome, plain.outcome.startsWith("\u5df2\u7ecf\u505c\u4e0b,\u505c\u6b62\u524d\u505a\u4e86\u8fd9\u4e9b:"))
        assertEquals(1, model.summaryRequests.get())
    }

    // \u7edd\u4e0d\u80fd\u5728\u65e0\u4eba\u503c\u5b88\u65f6\u542f\u7528:\u5b83\u4f1a\u53d1 KEYCODE_SLEEP \u8ba9\u624b\u673a\u7184\u5c4f\u4e0a\u9501,\u53ea\u6709\u4eba\u80fd\u8f93\u5165\u5bc6\u7801\u89e3\u9501\u3002
    // \u53ea\u5728\u7528\u6237\u672c\u4eba\u5728\u573a\u3001\u51c6\u5907\u597d\u89e3\u9501\u65f6\u624b\u52a8\u53bb\u6389 @Ignore \u8fd0\u884c\u3002
    @Ignore("needs user to unlock: pressing power locks the phone and only a person can unlock it")
    @Test
    fun lockPausesAndUnlockResumes() {
        startWithSettingsOpen()
        sh("input keyevent KEYCODE_SLEEP")
        model.feed("phone_back")
        assertEquals(TaskState.Held(TaskGate.LOCKED), awaitState { it == TaskState.Held(TaskGate.LOCKED) })
        // \u7531\u4eba\u89e3\u9501;\u89e3\u9501\u540e\u5e94\u81ea\u52a8\u7ee7\u7eed,\u4e0d\u9700\u8981\u70b9\u7ee7\u7eed
        val resumed = pollUntil(120_000) { DeviceTaskState.state.value.takeIf { it is TaskState.Running } }
        assertNotNull(resumed)
        assertEquals(3, model.awaitCall().number)
        finishAndAwait()
    }

    @Test
    fun scheduledTaskFailsAndNotifiesWhenUnlockIsNotAllowed() {
        val access = (context.applicationContext as OrbitApp).deviceAccess
        val wasEnabled = access.settings.config.value.enabled
        val power = context.getSystemService(PowerManager::class.java)
        val notifications = context.getSystemService(NotificationManager::class.java)
        val before = notifications.activeNotifications.map { it.key }.toSet()
        val conversation = "test-scheduled-unlock-${System.nanoTime()}"
        access.settings.setEnabled(false)
        try {
            TaskService.startTrigger(context, "\u6d4b\u8bd5\u5b9a\u65f6\u4efb\u52a1", conversation, conversation, null)
            assertEquals(1, model.awaitCall().number)
            sh("input keyevent KEYCODE_SLEEP")
            assertNotNull("screen did not turn off", pollUntil(5_000) { true.takeIf { !power.isInteractive } })

            model.feed("phone_launch_app", """{"package":"$SETTINGS"}""")
            val end = awaitState { it is TaskState.Failed } as TaskState.Failed
            val expected = context.getString(com.orbit.assistant.R.string.trigger_unlock_failed) + " [disabled]"
            assertEquals(expected, end.reason)
            assertEquals(FailKind.Environment, end.kind)

            val posted = pollUntil(5_000) {
                notifications.activeNotifications.firstOrNull {
                    it.key !in before && it.notification.channelId == TaskService.CHANNEL_RESULT &&
                        it.notification.extras.getCharSequence(Notification.EXTRA_TEXT) == expected
                }
            }
            assertNotNull("missing scheduled-task failure notification", posted)
        } finally {
            access.settings.setEnabled(wasEnabled)
            sh("input keyevent KEYCODE_WAKEUP")
        }
    }

    @Test
    fun scheduledPartialOutcomeKeepsOneShotPlan() {
        val id = "test-partial-trigger-${System.nanoTime()}"
        val plan = TriggerDefinition(id, "thread-$id", "\u6267\u884c\u90e8\u5206\u7ed3\u679c\u6d4b\u8bd5", System.currentTimeMillis() + 86_400_000)
        val judge = object : ChatModel {
            override val capabilities = Capabilities(toolCalls = false, vision = false, contextTokens = 8_000, reasoning = false)
            override suspend fun complete(system: String, messages: List<Message>, tools: List<ToolSpec>): ModelReply =
                ModelReply(listOf(Part.Text("""{"outcome":"partial","reason":"\u53ea\u5b8c\u6210\u4e86\u4e00\u90e8\u5206"}""")), StopReason.EndTurn, null)
        }
        started++
        testTasks.lightModelFactory = { _, _ -> judge }
        val flags = FeatureFlags.get(context)
        val oldQuit = flags.quitRequested()
        flags.setQuitRequested(false)
        try {
            TriggerRuntime.schedule(context, plan)
            TriggerRuntime.runNow(context, id)
            assertEquals(1, model.awaitCall().number)
            model.answer("\u5df2\u5b8c\u6210\u4e00\u90e8\u5206")

            val key = pollUntil(5_000) {
                TriggerRuntime.snapshot(context).windows.firstOrNull { it.triggerId == id }?.key
            } ?: error("trigger window was not created")
            val failed = pollUntil(20_000) {
                TriggerRuntime.snapshot(context).windows.firstOrNull { it.key == key }?.state
                    ?.takeIf { it == TriggerWindowState.Failed }
            }
            assertEquals(TriggerWindowState.Failed, failed)
            assertNotNull(TriggerRuntime.list(context).singleOrNull { it.id == id })
        } finally {
            TriggerRuntime.remove(context, id)
            testTasks.lightModelFactory = TaskEnvironment.defaultLightModelFactory
            flags.setQuitRequested(oldQuit)
        }
    }

    @Test
    fun uiTaskStillWaitsForManualUnlock() {
        val power = context.getSystemService(PowerManager::class.java)
        try {
            start("\u6d4b\u8bd5\u666e\u901a\u4efb\u52a1")
            assertEquals(1, model.awaitCall().number)
            sh("input keyevent KEYCODE_SLEEP")
            assertNotNull("screen did not turn off", pollUntil(5_000) { true.takeIf { !power.isInteractive } })

            model.feed("phone_launch_app", """{"package":"$SETTINGS"}""")
            assertEquals(TaskState.Held(TaskGate.LOCKED), awaitState { it == TaskState.Held(TaskGate.LOCKED) })
            Thread.sleep(1_500)
            assertEquals("ordinary task attempted unattended unlock", TaskState.Held(TaskGate.LOCKED), DeviceTaskState.state.value)
        } finally {
            sh("input keyevent KEYCODE_WAKEUP")
        }
    }

    private companion object {
        const val MAX_TASKS = 4
        val INTENT by lazy { com.orbit.assistant.core.prompt.Prompts.role("intent_gate") }
        val SUMMARY by lazy { com.orbit.assistant.core.prompt.Prompts.role("stop_summary") }
        val TITLE by lazy { com.orbit.assistant.core.prompt.Prompts.role("conversation_title") }
    }
}
