package com.orbit.assistant.task

import com.orbit.assistant.DeviceTaskState
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.AlarmClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.orbit.assistant.cap.phone.a11y.DeviceSupport
import com.orbit.assistant.cap.phone.a11y.DeviceSupport.SETTINGS
import com.orbit.assistant.cap.phone.a11y.DeviceSupport.pollUntil
import com.orbit.assistant.cap.phone.a11y.DeviceSupport.sh
import com.orbit.assistant.core.agent.SpeedFlags
import com.orbit.assistant.core.agent.TaskState
import com.orbit.assistant.settings.FeatureFlags
import com.orbit.assistant.shell.IOrbitShell
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Ignore
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * \u771f\u673a\u6d4b\u8bd5:\u5f00\u5173 parallelTasks \u6253\u5f00\u65f6,\u4e24\u4e2a\u5bf9\u8bdd\u7684\u4efb\u52a1\u540c\u65f6\u8dd1,\u5404\u5360\u4e00\u5757\u865a\u62df\u5c4f\u3002
 * \u9700\u8981\u5b89\u5353 14+\u3001\u5185\u7f6e\u52a9\u624b\u5728\u8fd0\u884c\u3001Orbit \u65e0\u969c\u788d\u670d\u52a1\u5df2\u5f00\u542f\u3002\u811a\u672c\u6a21\u578b\u6309\u5f00\u59cb\u987a\u5e8f\u5206\u7ed9\u4e24\u4e2a\u4efb\u52a1\u3002
 */
@RunWith(AndroidJUnit4::class)
class ParallelDeviceTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var shell: IOrbitShell
    private val models = listOf(ScriptedModel(), ScriptedModel())
    /** \u6309\u5bf9\u8bdd\u5206\u811a\u672c\u6a21\u578b:\u8d77\u6807\u9898\u7b49\u4e5f\u4f1a\u5411\u5de5\u5382\u8981\u6a21\u578b,\u6309\u8c03\u7528\u6b21\u6570\u5206\u4f1a\u9519\u4f4d;\u540c\u4e00\u5bf9\u8bdd(\u540c\u4e00\u4f1a\u8bdd\u53f7)\u59cb\u7ec8\u62ff\u540c\u4e00\u4e2a\u3002 */
    private val bySession = java.util.concurrent.ConcurrentHashMap<String, ScriptedModel>()
    private lateinit var priorFlags: SpeedFlags

    @Before
    fun setUp() {
        assumeTrue("parallel displays need Android 14+", Build.VERSION.SDK_INT >= ParallelCapability.MIN_SDK)
        shell = DeviceSupport.shell()
        DeviceSupport.service()
        sh("pm grant ${context.packageName} android.permission.POST_NOTIFICATIONS")
        val flags = FeatureFlags.get(context)
        // \u6740\u8fdb\u7a0b\u6d4b\u8bd5\u7684\u7b2c\u4e8c\u6b21\u8fd0\u884c:\u7b2c\u4e00\u6b21\u88ab\u6740\u65f6\u6ca1\u8dd1\u6536\u5c3e,\u5f00\u5173\u8fd8\u5f00\u7740;\u8981\u8fd8\u539f\u6210\u7b2c\u4e00\u6b21\u5f00\u59cb\u524d\u8bb0\u4e0b\u7684,\u4e0d\u662f\u6b64\u523b\u7684
        priorFlags = killRecord.takeIf { it.exists() }?.let { runCatching { SpeedFlags.parse(JSONObject(it.readText()).getString(FLAGS_KEY)) }.getOrNull() }
            ?: flags.speedFlags()
        flags.setSpeed(priorFlags.copy(parallelTasks = true))
        testTasks.modelFactory = { _, session ->
            synchronized(bySession) { bySession.getOrPut(session.id) { models[bySession.size.coerceAtMost(1)] } }
        }
        testTasks.lightModelFactory = { _, _ -> null }
        testTasks.visionModelFactory = { _, _ -> null }
    }

    @After
    fun tearDown() {
        if (!::priorFlags.isInitialized) return
        DeviceTaskState.runs.value.forEach { it.cancel() }
        pollUntil(15_000) { DeviceTaskState.busy.value.takeIf { !it } }
        FeatureFlags.get(context).setSpeed(priorFlags)
        testTasks.modelFactory = TaskEnvironment.defaultModelFactory
        testTasks.lightModelFactory = TaskEnvironment.defaultLightModelFactory
        testTasks.visionModelFactory = TaskEnvironment.defaultVisionModelFactory
    }

    private fun clockPackage(): String =
        context.packageManager.resolveActivity(Intent(AlarmClock.ACTION_SHOW_ALARMS), 0)?.activityInfo?.packageName
            ?: error("no clock app handles ACTION_SHOW_ALARMS")

    /** \u5f00\u4e00\u4e2a\u65b0\u5bf9\u8bdd\u7684\u4efb\u52a1,\u7b49\u5b83\u7684\u6a21\u578b\u7b2c\u4e00\u6b21\u88ab\u8c03\u5230;\u8fd4\u56de\u5bf9\u8bdd\u7f16\u53f7\u3002 */
    private fun startTask(goal: String, model: ScriptedModel): String {
        val before = DeviceTaskState.conversationId.value
        TaskService.start(context, goal)
        assertEquals(1, model.awaitCall().number)
        return pollUntil(5_000) { DeviceTaskState.conversationId.value?.takeIf { it != before } } ?: error("task did not start")
    }

    private fun displayOf(conversationId: String): Int =
        pollUntil(10_000) { DeviceTaskState.run(conversationId)?.displayId?.value?.takeIf { it >= 0 } } ?: -1

    private fun finish(model: ScriptedModel) = model.answer("done")

    private fun ended(conversationId: String): TaskState? {
        val run = DeviceTaskState.run(conversationId) ?: return TaskState.Cancelled
        return run.state.value.takeIf { it is TaskState.Succeeded || it is TaskState.Failed || it is TaskState.Cancelled }
    }

    /** \u4e24\u4e2a\u4efb\u52a1\u540c\u65f6\u8dd1\u5728\u4e24\u5757\u5c4f\u4e0a,\u90fd\u80fd\u505a\u5b8c;\u671f\u95f4\u7528\u6237\u7684\u4e3b\u5c4f\u4e0d\u53d7\u5f71\u54cd\u3002 */
    @Test
    fun twoTasksRunOnTwoDisplays() {
        val mainBefore = DeviceSupport.mainScreenState(shell)
        val (a, b) = models
        val first = startTask("\u8bbe\u7f6e\u7248\u672c\u53f7", a)
        val second = startTask("\u5728\u65f6\u949f\u91cc\u65b0\u5efa\u4e00\u4e2a\u5e26\u6807\u8bb0\u7684\u95f9\u949f", b)
        assertEquals(2, DeviceTaskState.runs.value.size)

        a.feed("phone_launch_app", """{"package":"$SETTINGS"}""")
        b.feed("phone_launch_app", """{"package":"${clockPackage()}"}""")
        assertEquals(2, a.awaitCall().number)
        assertEquals(2, b.awaitCall().number)
        val displayA = displayOf(first)
        val displayB = displayOf(second)
        assertTrue("displays $displayA / $displayB", displayA > 0 && displayB > 0)
        assertNotEquals(displayA, displayB)
        assertTrue(shell.topTaskId(displayA) >= 0)
        assertTrue(shell.topTaskId(displayB) >= 0)
        // \u4e24\u5757\u5c4f\u5404\u81ea\u64cd\u4f5c,\u4e3b\u5c4f\u7684\u7126\u70b9\u4e0e\u6700\u4e0a\u9762\u7684\u4efb\u52a1\u90fd\u4e0d\u53d8
        a.feed("phone_back")
        b.feed("phone_back")
        assertEquals(3, a.awaitCall().number)
        assertEquals(3, b.awaitCall().number)
        assertEquals(mainBefore, DeviceSupport.mainScreenState(shell))

        finish(a)
        finish(b)
        assertNotNull(pollUntil(20_000) { ended(first) })
        assertNotNull(pollUntil(20_000) { ended(second) })
        assertNotNull(pollUntil(15_000) { DeviceTaskState.busy.value.takeIf { !it } })
        assertFalse("Orbit display left behind", "orbit-agent" in sh("dumpsys display"))
    }

    /** \u4e24\u4e2a\u4efb\u52a1\u90fd\u8981\u5f00\u8bbe\u7f6e:\u540e\u5f00\u7684\u90a3\u4e2a\u62ff\u5230 app_in_use_by_other_task,\u4e0d\u628a\u8bbe\u7f6e\u4ece\u7b2c\u4e00\u4e2a\u4efb\u52a1\u624b\u91cc\u62a2\u8d70\u3002 */
    @Test
    fun sameAppSecondTaskGetsConflictError() {
        val (a, b) = models
        val first = startTask("\u8bbe\u7f6e\u7248\u672c\u53f7", a)
        a.feed("phone_launch_app", """{"package":"$SETTINGS"}""")
        assertEquals(2, a.awaitCall().number)
        val displayA = displayOf(first)
        val settingsTask = shell.topTaskId(displayA)

        startTask("\u8bbe\u7f6e\u91cc\u770b\u5b58\u50a8", b)
        b.feed("phone_launch_app", """{"package":"$SETTINGS"}""")
        val result = b.awaitCall().messages.last().toString()
        assertTrue(result, "app_in_use_by_other_task" in result)
        assertEquals(settingsTask, shell.topTaskId(displayA))

        finish(a)
        finish(b)
        assertNotNull(pollUntil(15_000) { DeviceTaskState.busy.value.takeIf { !it } })
    }

    /**
     * Review Focus 5:\u4e24\u4e2a\u4efb\u52a1\u8fdb\u884c\u4e2d Orbit \u8fdb\u7a0b\u88ab\u6740,\u4e0b\u6b21\u542f\u52a8\u4e24\u4e2a\u5305\u7684 PLAY_AUDIO \u90fd\u6062\u590d,Orbit \u7684\u865a\u62df\u5c4f\u90fd\u4e0d\u5728\u4e86\u3002
     * \u6d4b\u8bd5\u8dd1\u5728 Orbit \u8fdb\u7a0b\u91cc,\u6740\u8fdb\u7a0b\u4f1a\u8fde\u6d4b\u8bd5\u4e00\u8d77\u7ed3\u675f,\u6240\u4ee5\u5206\u4e24\u6b21\u8fd0\u884c,\u4e2d\u95f4\u7531\u5916\u9762\u6740\u8fdb\u7a0b:
     * \u7b2c\u4e00\u6b21\u5e03\u7f6e\u597d\u3001\u5728 files/parallel-kill-test.json \u7559\u4e0b\u8bb0\u5f55(\u4e24\u4e2a\u5305\u539f\u6765\u7684 PLAY_AUDIO \u548c\u5f00\u59cb\u524d\u7684\u5f00\u5173),\u7136\u540e\u7b49\u7740;
     * \u770b\u5230\u8bb0\u5f55\u51fa\u73b0\u540e\u5728\u5f00\u53d1\u673a\u4e0a\u8dd1 `adb shell am force-stop <Orbit \u5305\u540d>`(\u8fd9\u6b21\u62a5\u5d29\u6e83)\u3002
     * \u7b2c\u4e8c\u6b21(\u8fdb\u7a0b\u91cd\u65b0\u62c9\u8d77,\u542f\u52a8\u65f6\u505a\u6062\u590d)\u6309\u8bb0\u5f55\u68c0\u67e5,\u5e76\u628a\u5f00\u5173\u8fd8\u539f\u6210\u8bb0\u5f55\u91cc\u7684(\u7b2c\u4e00\u6b21\u88ab\u6740\u65f6\u6ca1\u8dd1\u6536\u5c3e)\u3002
     * \u6ce8\u610f:force-stop \u4f1a\u628a Orbit \u4ece\u5df2\u5f00\u542f\u7684\u65e0\u969c\u788d\u670d\u52a1\u91cc\u53bb\u6389(\u7cfb\u7edf\u884c\u4e3a),\u7b2c\u4e8c\u6b21\u8fd0\u884c\u524d\u8981\u91cd\u65b0\u5f00\u542f\u3002
     */
    private val killRecord get() = File(context.filesDir, "parallel-kill-test.json")

    @Ignore("two-run manual procedure: needs an external `adb shell am force-stop` while this test waits; a normal run would sit for 120 s and then fail")
    @Test
    fun killDuringTwoTasksRecovers() {
        val record = killRecord
        if (record.exists()) {
            val saved = JSONObject(record.readText())
            record.delete()
            try {
                for (pkg in saved.keys()) {
                    if (pkg == FLAGS_KEY) continue
                    assertEquals(pkg, saved.getString(pkg), pollUntil(60_000) { shell.getAudioMode(pkg)?.takeIf { it == saved.getString(pkg) } })
                }
                assertFalse("Orbit display left behind", "orbit-agent" in sh("dumpsys display"))
            } finally {
                // \u6536\u5c3e\u91cc\u4e5f\u4f1a\u8fd8\u539f;\u8fd9\u91cc\u5148\u8fd8\u539f,\u65ad\u8a00\u5931\u8d25\u65f6\u5f00\u5173\u4e5f\u4e0d\u7559\u7740\u5f00
                FeatureFlags.get(context).setSpeed(priorFlags)
            }
            return
        }
        val clock = clockPackage()
        val prior = JSONObject().put(SETTINGS, shell.getAudioMode(SETTINGS)).put(clock, shell.getAudioMode(clock))
            .put(FLAGS_KEY, priorFlags.describe())
        val (a, b) = models
        startTask("\u8bbe\u7f6e\u7248\u672c\u53f7", a)
        startTask("\u5728\u65f6\u949f\u91cc\u65b0\u5efa\u4e00\u4e2a\u5e26\u6807\u8bb0\u7684\u95f9\u949f", b)
        a.feed("phone_launch_app", """{"package":"$SETTINGS"}""")
        b.feed("phone_launch_app", """{"package":"$clock"}""")
        assertEquals(2, a.awaitCall().number)
        assertEquals(2, b.awaitCall().number)
        assertEquals("ignore", pollUntil(5_000) { shell.getAudioMode(SETTINGS)?.takeIf { it == "ignore" } })
        assertEquals("ignore", pollUntil(5_000) { shell.getAudioMode(clock)?.takeIf { it == "ignore" } })
        record.writeText(prior.toString())
        // \u8fdb\u7a0b\u5185\u653e\u5230\u540e\u53f0\u7684\u81ea\u6740\u547d\u4ee4\u4e0d\u4f1a\u6267\u884c(\u968f\u6d4b\u8bd5\u7684 shell \u4f1a\u8bdd\u4e00\u8d77\u7ed3\u675f),\u53ea\u80fd\u7531\u5916\u9762\u7ed3\u675f:
        // \u770b\u5230\u8bb0\u5f55\u6587\u4ef6\u51fa\u73b0\u540e\u5728\u5f00\u53d1\u673a\u4e0a\u8dd1 adb shell am force-stop <\u5305\u540d>\u3002\u7b49\u4e0d\u5230\u5c31\u6e05\u6389\u8bb0\u5f55\u3001\u6309\u5931\u8d25\u6536\u5c3e
        Thread.sleep(KILL_WAIT_MS)
        record.delete()
        error("Orbit was not killed: run `adb shell am force-stop ${context.packageName}` after ${record.name} appears, then rerun this test")
    }

    private companion object {
        const val FLAGS_KEY = "speed_flags"
        const val KILL_WAIT_MS = 120_000L
    }
}
