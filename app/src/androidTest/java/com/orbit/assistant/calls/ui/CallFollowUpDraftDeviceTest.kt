package com.orbit.assistant.calls.ui

import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.orbit.assistant.OrbitApp
import com.orbit.assistant.R
import com.orbit.assistant.calls.*
import com.orbit.assistant.ui.theme.OrbitTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import com.orbit.assistant.chat.ui.draft
import com.orbit.assistant.settings.ui.models.edit
import com.orbit.assistant.settings.ui.models.use

@RunWith(AndroidJUnit4::class)
class CallFollowUpDraftDeviceTest {
    @get:Rule val compose = createComposeRule()

    @Test fun failedSaveKeepsEditsAndSuccessfulSaveCanBeCopiedAndReopened() =
        exerciseDraft("\u5173\u4e8e\u521a\u624d\u7684\u7535\u8bdd\uff0c\u5df2\u8bb0\u4e0b\u60a8\u9700\u8981\u4e86\u89e3\u5e8a\u57ab\u7684\u9700\u6c42\u3002\u5c3a\u5bf8\u548c\u6570\u91cf\u8fd8\u5f85\u786e\u8ba4\uff0c\u65b9\u4fbf\u65f6\u8bf7\u8865\u5145\u4e00\u4e0b\uff0c\u4fbf\u4e8e\u6574\u7406\u62a5\u4ef7\u3002")

    @Test fun missingDraftCanBeWrittenSavedAndCopied() = exerciseDraft(null)

    private fun exerciseDraft(draft: String?) {
        val app = ApplicationProvider.getApplicationContext<OrbitApp>()
        val edited = "\u5173\u4e8e\u521a\u624d\u7684\u7535\u8bdd\uff0c\u8bf7\u8865\u5145\u5e8a\u57ab\u5c3a\u5bf8\u548c\u6570\u91cf\uff0c\u6536\u5230\u540e\u518d\u6574\u7406\u62a5\u4ef7\u3002"
        val record = CallRecord("follow-up-fixture", "\u6d4b\u8bd5\u5ba2\u6237", CallDirection.OUTGOING,
            1794691200000, 1794691260000, "\u901a\u8bdd\u5df2\u7ed3\u675f", emptyList(),
            summary = CallSummary(purpose = "\u4e86\u89e3\u5e8a\u57ab\u91c7\u8d2d\u9700\u6c42", highlights = listOf("\u9700\u8981\u5e8a\u57ab\u62a5\u4ef7"),
                uncertainties = listOf("\u5c3a\u5bf8\u3001\u6570\u91cf\u5f85\u786e\u8ba4"), followUpDraft = draft), summaryStatus = SummaryStatus.READY)
        var stored = listOf(record)
        var failWrite = true
        val storage = object : CallHistory.Storage {
            override fun read() = stored
            override fun write(records: List<CallRecord>): Boolean {
                if (failWrite) return false
                stored = records
                return true
            }
        }
        val history = CallHistory(storage)
        runBlocking { history.load() }
        compose.setContent {
            val records by history.state.collectAsState()
            OrbitTheme {
                Column(Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
                    CallHistorySection(records, false, { _, _ -> CallActionResult(true, "") },
                        { CallActionResult(true, "") }, { CallActionResult(true, "") }, { CallActionResult(true, "") },
                        focusRecordId = record.id,
                        onSaveDraft = { id, text -> CallActionResult(history.saveFollowUpDraft(id, text) == CallHistory.Result.SAVED, "") })
                }
            }
        }
        val entry = if (draft == null) "call-draft-create" else "call-draft-edit"
        compose.onNodeWithTag(entry).performScrollTo()
        snapshot(app, if (draft == null) "create" else "draft")
        if (draft == null) compose.onNodeWithTag("call-draft-copy").assertDoesNotExist()
        compose.onNodeWithTag(entry).performClick()
        if (draft == null) compose.onNodeWithTag("call-draft-save").assertIsNotEnabled()
        compose.onNodeWithTag("call-draft-input").performTextReplacement(edited)
        compose.onNodeWithTag("call-draft-save").performClick()
        compose.onNodeWithText(app.getString(R.string.calls_draft_save_failed)).assertExists()
        compose.onNodeWithTag("call-draft-input").assertTextContains(edited)
        compose.runOnIdle { assertEquals(draft, stored.single().summary!!.followUpDraft); failWrite = false }
        snapshot(app, "edit")
        compose.onNodeWithTag("call-draft-save").performClick()
        compose.waitUntil {
            compose.onAllNodes(hasTestTag("call-draft-text") and hasText(edited)).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("call-draft-input").assertDoesNotExist()
        compose.onNodeWithTag("call-draft-text").assertTextEquals(edited)
        compose.onNodeWithTag("call-draft-copy").performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals(edited, app.getSystemService(ClipboardManager::class.java).primaryClip!!.getItemAt(0).text.toString())
        }
        runBlocking {
            val reopened = CallHistory(storage)
            reopened.load()
            assertEquals(edited, reopened.state.value.single().summary!!.followUpDraft)
        }
    }

    private fun snapshot(context: Context, name: String) {
        compose.waitForIdle()
        val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        File(context.getExternalFilesDir(null), "follow-up-$name-${bitmap.width}.png").outputStream().use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        bitmap.recycle()
    }
}
