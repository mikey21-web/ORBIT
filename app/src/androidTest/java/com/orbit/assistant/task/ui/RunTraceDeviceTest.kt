package com.orbit.assistant.task.ui

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.orbit.assistant.ChineseUi
import com.orbit.assistant.OrbitApp
import com.orbit.assistant.core.model.ChatModel
import com.orbit.assistant.core.model.Message
import com.orbit.assistant.core.model.ToolSpec
import com.orbit.assistant.core.model.BearerToken
import com.orbit.assistant.core.model.Capabilities
import com.orbit.assistant.core.model.ResponsesModel
import com.orbit.assistant.settings.Prerequisites
import com.orbit.assistant.task.TaskEnvironment
import com.orbit.assistant.task.testTasks
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import java.io.ByteArrayOutputStream
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import com.orbit.assistant.settings.ui.models.edit
import com.orbit.assistant.settings.ui.models.use
import com.orbit.assistant.ui.MainActivity
import com.orbit.assistant.ui.awaitOne
import com.orbit.assistant.ui.clickInDialog

/** Exercise the installed app's settings, TaskRun, recording and timeline with a local Responses endpoint. */
@RunWith(AndroidJUnit4::class)
class RunTraceDeviceTest {
    @get:Rule(order = Int.MIN_VALUE) val chinese = ChineseUi()
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun releaseIgnoresAPreviouslyEnabledRecordingPreference() {
        org.junit.Assume.assumeFalse(com.orbit.assistant.record.DetailedTraces.supportedBuild)
        val app = compose.activity.application as OrbitApp
        val prefs = app.getSharedPreferences("trace_settings", android.content.Context.MODE_PRIVATE)
        val previous = prefs.getBoolean("enabled", false)
        try {
            prefs.edit().putBoolean("enabled", true).apply()
            assertTrue(!app.detailedTraces.enabled && app.detailedTraces.ticket() == null)
            assertTrue(app.detailedTraces.start(null, "release-check") == null)
        } finally {
            prefs.edit().putBoolean("enabled", previous).apply()
        }
    }

    @Test fun recordsAndViewsARequestFromTheSettingsSwitch() {
        org.junit.Assume.assumeTrue(com.orbit.assistant.record.DetailedTraces.supportedBuild)
        val app = compose.activity.application as OrbitApp
        val previous = app.detailedTraces.enabled
        val previousLimit = app.detailedTraces.limitMiB
        MockWebServer().use { server ->
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    return MockResponse().setHeader("Content-Type", "application/json")
                    .setBody("""{"status":"completed","output":[{"type":"message","content":[{"type":"output_text","text":"\u5b8c\u6210"}]}],"usage":{"input_tokens":1200,"input_tokens_details":{"cached_tokens":512},"output_tokens":2}}""")
                }
            }
            server.start()
            val model = ResponsesModel(server.url("/v1").toString(), BearerToken.fixed(null), "trace-device",
                Capabilities(true, false, 128_000, false), OkHttpClient())
            try {
                app.detailedTraces.setEnabled(false)
                // One local request exercises clipping without a long task or a large chat reply.
                val fixture = object : ChatModel by model {
                    override suspend fun complete(system: String, messages: List<Message>, tools: List<ToolSpec>) =
                        model.complete(system + " fixture".repeat(5_000), messages, tools)
                }
                testTasks.modelFactory = { _, _ -> fixture }
                testTasks.lightModelFactory = { _, _ -> null }
                testTasks.visionModelFactory = { _, _ -> null }
                // A fresh install starts on the optional setup page above the chat.
                compose.waitForIdle()
                if (compose.onAllNodesWithContentDescription("\u83dc\u5355").fetchSemanticsNodes().isEmpty()) {
                    compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
                }
                compose.onNodeWithContentDescription("\u83dc\u5355").performClick()
                compose.onNodeWithText("\u8bbe\u7f6e").performClick()
                compose.onNodeWithText("\u8bb0\u5f55\u8be6\u7ec6 Trace").assertDoesNotExist()
                compose.onNode(hasText("\u9ad8\u7ea7") and hasClickAction()).performScrollTo().performClick() // \u5f00\u53d1\u8005\u9009\u9879\u5f52\u5728\u300c\u9ad8\u7ea7\u300d\u91cc
                compose.onNodeWithText("\u5f00\u53d1\u8005\u9009\u9879").performScrollTo().performClick()
                compose.onNodeWithText("Trace \u5b58\u50a8\u4e0a\u9650").performScrollTo().performClick()
                compose.onNode(hasSetTextAction()).performTextReplacement("0")
                compose.onNode(hasText("\u4fdd\u5b58") and hasClickAction() and hasAnyAncestor(isDialog())).assertIsNotEnabled()
                compose.onNode(hasSetTextAction()).performTextReplacement("37")
                compose.clickInDialog("\u4fdd\u5b58")
                compose.awaitOne("37 MiB").assertExists()
                assertTrue(com.orbit.assistant.record.DetailedTraces(app).limitMiB == 37)
                compose.onNodeWithText("\u8bb0\u5f55\u8be6\u7ec6 Trace").performScrollTo().performClick()
                assertTrue(app.detailedTraces.enabled)
                compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() } // \u56de\u300c\u9ad8\u7ea7\u300d
                compose.awaitOne("\u5f00\u53d1\u8005\u9009\u9879").assertExists()
                compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
                compose.awaitOne("\u8bbe\u7f6e").assertExists()
                compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
                // \u8bbe\u7f6e\u662f\u4ece\u4fa7\u680f\u8fdb\u7684:\u9000\u51fa\u8bbe\u7f6e\u56de\u5230\u6253\u5f00\u7740\u7684\u4fa7\u680f,\u518d\u8fd4\u56de\u4e00\u6b21\u6536\u8d77\u5b83,\u9732\u51fa\u5bf9\u8bdd\u9875
                compose.waitUntil(10_000) { compose.onAllNodesWithTag("drawer").fetchSemanticsNodes().isNotEmpty() }
                compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
                compose.waitUntil(10_000) { runCatching { compose.onNodeWithTag("drawer").assertIsNotDisplayed() }.isSuccess }
                compose.runOnUiThread {
                    app.chat.newConversation()
                    assertTrue(app.chat.send("\u8bf7\u56de\u590d\u5b8c\u6210\uff0cTRACE_FIXTURE", Prerequisites.Check(emptyList())))
                }
                compose.waitUntil(30_000) { compose.onAllNodesWithContentDescription("\u67e5\u770b\u8fc7\u7a0b").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithContentDescription("\u67e5\u770b\u8fc7\u7a0b").performSemanticsAction(SemanticsActions.OnClick)
                compose.waitUntil(15_000) { compose.onAllNodesWithText("\u8fd0\u884c\u8fc7\u7a0b").fetchSemanticsNodes().isNotEmpty() }
                // \u8fd0\u884c\u8fc7\u7a0b\u9875\u5148\u51fa\u6807\u9898\u3001\u518d\u8bfb\u51fa\u8fd9\u6b21\u8fd0\u884c\u7684\u5934\u90e8:\u7b49\u5934\u90e8\u91cc\u300c\u66f4\u591a\u8be6\u60c5\u300d\u90a3\u4e00\u884c\u51fa\u6765
                compose.waitUntil(10_000) { compose.onAllNodesWithText("\u66f4\u591a\u8be6\u60c5").fetchSemanticsNodes().isNotEmpty() }
                compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("\u8be6\u7ec6 Trace"))
                compose.onNodeWithText("\u8be6\u7ec6 Trace").performScrollTo().performClick()
                // \u9875\u9762\u5728\u4efb\u52a1\u521a\u5f00\u59cb\u65f6\u5c31\u6253\u5f00\u4e86:\u8bf7\u6c42\u90a3\u4e00\u884c\u8981\u7b49\u8fd9\u6b21\u8bf7\u6c42\u5f55\u5b8c\u3001\u9875\u9762\u91cd\u8bfb\u4e4b\u540e\u624d\u51fa\u6765
                val usage = "\u8f93\u5165 1200 · \u7f13\u5b58\u8bfb\u53d6 512 · \u672a\u547d\u4e2d 688"
                compose.waitUntil(30_000) { compose.onAllNodesWithText(usage, substring = true).fetchSemanticsNodes().isNotEmpty() }
                val run = com.orbit.assistant.record.RunStore(app).list().first { "TRACE_FIXTURE" in it.goal }
                compose.waitUntil(30_000) { !app.detailedTraces.store.recording(run.id) }
                // \u8bf7\u6c42\u6b63\u6587\u88ab\u622a\u8fc7,\u5f55\u5b8c\u7684\u6574\u6b21 Trace \u4ecd\u6807\u300c\u90e8\u5206\u8bb0\u5f55\u300d
                compose.waitUntil(5_000) { compose.onAllNodesWithText("\u90e8\u5206\u8bb0\u5f55").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithText(usage, substring = true).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
                compose.onNodeWithText("\u4fdd\u5b58\u672c\u6b21 Trace").assertExists()
                val bytes = ByteArrayOutputStream().also { app.detailedTraces.store.archive(run.id)!!.save(it, false) }.toByteArray()
                assertTrue(bytes.isNotEmpty() && "TRACE_FIXTURE" !in bytes.decodeToString())
            } finally {
                app.detailedTraces.setEnabled(previous)
                app.detailedTraces.setLimitMiB(previousLimit)
                testTasks.modelFactory = TaskEnvironment.defaultModelFactory
                testTasks.lightModelFactory = TaskEnvironment.defaultLightModelFactory
                testTasks.visionModelFactory = TaskEnvironment.defaultVisionModelFactory
            }
        }
    }
}
