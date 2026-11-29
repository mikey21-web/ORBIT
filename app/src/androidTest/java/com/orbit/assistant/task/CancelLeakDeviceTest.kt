package com.orbit.assistant.task

import com.orbit.assistant.DeviceTaskState
import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.orbit.assistant.cap.phone.a11y.DeviceSupport
import com.orbit.assistant.cap.phone.a11y.DeviceSupport.SETTINGS
import com.orbit.assistant.cap.phone.a11y.DeviceSupport.pollUntil
import com.orbit.assistant.cap.phone.a11y.DeviceSupport.sh
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.atomic.AtomicInteger

/**
 * \u771f\u673a\u6d4b\u8bd5:\u4efb\u52a1\u521a\u5f00\u59cb\u5efa\u865a\u62df\u5c4f\u6216\u7f51\u9875\u663e\u793a\u5c31\u88ab\u53d6\u6d88,\u53cd\u590d 20 \u6b21,\u6536\u5c3e\u540e\u7cfb\u7edf\u91cc\u4e0d\u7559 Orbit \u7684\u663e\u793a\u3002
 * \u53d6\u6d88\u7684\u65f6\u673a\u9519\u5f00,\u843d\u5728\u5efa\u5c4f\u524d\u540e\u7684\u4e0d\u540c\u4f4d\u7f6e\u3002\u9700\u8981\u5185\u7f6e\u52a9\u624b\u5728\u8fd0\u884c\u3001Orbit \u65e0\u969c\u788d\u670d\u52a1\u5df2\u5f00\u542f\u3002
 */
@RunWith(AndroidJUnit4::class)
class CancelLeakDeviceTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val models = List(ROUNDS) { ScriptedModel() }
    private val handed = AtomicInteger()

    @Before
    fun setUp() {
        DeviceSupport.shell()
        DeviceSupport.service()
        sh("pm grant ${context.packageName} android.permission.POST_NOTIFICATIONS")
        testTasks.modelFactory = { _, _ -> models[handed.getAndIncrement().coerceAtMost(ROUNDS - 1)] }
        testTasks.lightModelFactory = { _, _ -> null }
        testTasks.visionModelFactory = { _, _ -> null }
    }

    @After
    fun tearDown() {
        TaskService.cancel(context)
        pollUntil(15_000) { DeviceTaskState.busy.value.takeIf { !it } }
        sh("am force-stop $SETTINGS")
        testTasks.modelFactory = TaskEnvironment.defaultModelFactory
        testTasks.lightModelFactory = TaskEnvironment.defaultLightModelFactory
        testTasks.visionModelFactory = TaskEnvironment.defaultVisionModelFactory
    }

    @Test
    fun quickCancelLeavesNoDisplay() {
        repeat(ROUNDS) { i ->
            val model = models[i]
            TaskService.start(context, "\u6d4b\u8bd5\u4efb\u52a1 $i")
            assertEquals(1, model.awaitCall().number)
            // \u8f6e\u6d41\u5efa\u865a\u62df\u5c4f\u3001\u7f51\u9875\u663e\u793a
            if (i % 2 == 0) model.feed("phone_launch_app", """{"package":"$SETTINGS"}""")
            else model.feed("web_navigate", """{"url":"https://example.com/"}""")
            Thread.sleep((i / 2 % 5) * 40L)
            TaskService.cancel(context)
            assertNotNull("round $i did not end", pollUntil(15_000) { DeviceTaskState.busy.value.takeIf { !it } })
        }
        val displays = sh("dumpsys display")
        assertFalse("Orbit agent display left behind", "orbit-agent" in displays)
        assertFalse("Orbit web display left behind", "orbit-web" in displays)
    }

    private companion object {
        const val ROUNDS = 20
    }
}
