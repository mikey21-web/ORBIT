package com.orbit.assistant.cap.sandbox

import com.orbit.assistant.DeviceTaskState
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.orbit.assistant.cap.phone.a11y.DeviceSupport
import com.orbit.assistant.cap.phone.a11y.DeviceSupport.pollUntil
import com.orbit.assistant.cap.phone.a11y.DeviceSupport.sh
import com.orbit.assistant.core.agent.TaskState
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.model.Role
import com.orbit.assistant.core.cap.sandbox.SandboxStatus
import com.orbit.assistant.task.ScriptedModel
import com.orbit.assistant.task.TaskService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Collections
import java.util.UUID
import com.orbit.assistant.task.testTasks
import com.orbit.assistant.task.TaskEnvironment

/**
 * \u6c99\u7bb1\u63a5\u8fdb\u4efb\u52a1:\u811a\u672c\u6a21\u578b\u5728\u4efb\u52a1\u91cc\u5199\u6587\u4ef6\u3001\u8dd1\u547d\u4ee4\u3001\u8dd1\u6280\u80fd\u811a\u672c\u3002\u9700\u8981\u6c99\u7bb1\u5df2\u88c5\u597d(\u8bbe\u7f6e → \u6c99\u7bb1 → \u5b89\u88c5),\u6ca1\u88c5\u5c31\u8df3\u8fc7\u3002
 * \u771f\u6a21\u578b\u7684\u4e00\u6b21(-e liveSandbox 1,\u7528\u5df2\u914d\u7f6e\u7684\u6a21\u578b)\u8bb0\u5f55\u5b83\u6709\u6ca1\u6709\u7528 run_command\u3002
 */
@RunWith(AndroidJUnit4::class)
class SandboxTaskDeviceTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val args = InstrumentationRegistry.getArguments()
    private val model = ScriptedModel()
    private val states = Collections.synchronizedList(mutableListOf<TaskState>())
    private val watch = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Before fun setUp() {
        assumeTrue("sandbox not installed", SandboxState.get(context).status.value is SandboxStatus.Ready)
        DeviceSupport.shell()
        DeviceSupport.service()
        sh("pm grant ${context.packageName} android.permission.POST_NOTIFICATIONS")
        testTasks.modelFactory = { _, _ -> model }
        testTasks.lightModelFactory = { _, _ -> null }
        testTasks.visionModelFactory = { _, _ -> null }
        watch.launch { DeviceTaskState.state.collect { states += it } }
    }

    @After fun tearDown() {
        watch.cancel()
        TaskService.cancel(context)
        pollUntil(15_000) { DeviceTaskState.busy.value.takeIf { !it } }
        testTasks.modelFactory = TaskEnvironment.defaultModelFactory
        testTasks.lightModelFactory = TaskEnvironment.defaultLightModelFactory
        testTasks.visionModelFactory = TaskEnvironment.defaultVisionModelFactory
    }

    private fun lastToolResult(call: ScriptedModel.Call): String =
        call.messages.last { it.role == Role.Tool }.parts.filterIsInstance<Part.ToolResult>().first().content

    private fun awaitEnd(timeoutMs: Long = 60_000): TaskState? =
        pollUntil(timeoutMs) { DeviceTaskState.state.value.takeIf { it is TaskState.Succeeded || it is TaskState.Failed || it is TaskState.Cancelled } }

    @Test fun scriptedModelRunsCommandInTask() {
        TaskService.start(context, "\u628a 1 \u5230 10 \u52a0\u8d77\u6765", "sandbox-task-${UUID.randomUUID()}")
        model.awaitCall()
        model.feed("write_file", """{"path":"sum.py","content":"print(sum(range(1, 11)))\n"}""")
        model.awaitCall()
        model.feed("run_command", """{"command":"python3 sum.py"}""")
        val after = model.awaitCall()
        val result = lastToolResult(after)
        assertTrue(result, result.contains("\"output\":\"55\\n\""))
        model.answer("55")
        val end = awaitEnd()
        assertTrue("$end", end is TaskState.Succeeded && "55" in end.answer)
        // \u4efb\u52a1\u5361\u7247\u4e0a\u663e\u793a\u8fc7\u6c99\u7bb1\u8fd9\u4e00\u6b65
        assertTrue(states.toString(), states.any { it is TaskState.Running && it.note.startsWith("\u6b63\u5728\u5904\u7406\u6587\u4ef6:python3 sum.py") })
    }

    @Test fun scriptArgsWithSpacesReachScript() {
        // \u6d4b\u8bd5\u6280\u80fd\u7ecf\u300c\u6253\u5305\u7684\u90a3\u4efd\u300d\u52a0\u8fdb\u53bb:\u6e05\u5355\u548c\u811a\u672c\u6838\u5bf9\u90fd\u4ee5\u6253\u5305\u7684\u4e3a\u51c6,\u76f4\u63a5\u5199\u8fdb\u6c99\u7bb1\u76ee\u5f55\u7684\u4f1a\u88ab\u6362\u56de\u53bb
        SkillsSync.extraForTests = mapOf(
            "skills/orbit-device-test/scripts/manifest.json" to """[{"file":"scripts/echo.py","runnable":true}]""".toByteArray(),
            "skills/orbit-device-test/scripts/echo.py" to "import sys\nfor a in sys.argv[1:]:\n    print(a)\n".toByteArray(),
        )
        try {
            TaskService.start(context, "\u56de\u663e\u53c2\u6570", "sandbox-args-${UUID.randomUUID()}")
            model.awaitCall()
            model.feed("run_bundled_script", """{"source":"skills/orbit-device-test","script":"scripts/echo.py","args":["\u62a5\u8868 (1).csv","a;rm -rf /","\"q\""]}""")
            val result = lastToolResult(model.awaitCall())
            assertTrue(result, result.contains("\"exitCode\":0"))
            assertTrue(result, result.contains("\u62a5\u8868 (1).csv\\na;rm -rf /\\n\\\"q\\\"\\n"))
            model.answer("\u597d\u4e86")
            assertNotNull(awaitEnd())
        } finally {
            SkillsSync.extraForTests = emptyMap()
            runBlocking { SkillsSync.sync(SandboxDirs(context)) }
        }
    }

    /** \u771f\u6a21\u578b(\u5df2\u5728 App \u91cc\u914d\u597d\u7684\u90a3\u4e2a):\u7b97 1 \u5230 100 \u7684\u5e73\u65b9\u548c,\u8bb0\u4e0b\u6709\u6ca1\u6709\u7528\u6c99\u7bb1\u3002\u53ea\u5728 -e liveSandbox 1 \u65f6\u8dd1\u3002 */
    @Test fun liveModelUsesSandboxForArithmetic() {
        assumeTrue("pass -e liveSandbox 1 to run", args.getString("liveSandbox") == "1")
        testTasks.modelFactory = TaskEnvironment.defaultModelFactory
        testTasks.lightModelFactory = TaskEnvironment.defaultLightModelFactory
        TaskService.start(context, "\u628a 1 \u5230 100 \u7684\u5e73\u65b9\u548c\u7b97\u51fa\u6765", "sandbox-live-${UUID.randomUUID()}")
        val end = awaitEnd(300_000)
        val tools = states.mapNotNull { (it as? TaskState.Running)?.tool }.distinct()
        Log.i(TAG, "live sandbox run: end=$end tools=$tools usedRunCommand=${"run_command" in tools}")
        assertTrue("$end", end is TaskState.Succeeded && "338350" in end.answer)
        assertEquals(true, tools.isNotEmpty())
    }

    private companion object {
        const val TAG = "SandboxTaskDeviceTest"
    }
}
