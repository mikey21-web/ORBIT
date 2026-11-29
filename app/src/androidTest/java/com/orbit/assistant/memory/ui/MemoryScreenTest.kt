package com.orbit.assistant.memory.ui

import com.orbit.assistant.ChineseUi
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.orbit.assistant.core.learn.memory.MemoryItem
import com.orbit.assistant.core.learn.memory.MemoryKind
import com.orbit.assistant.core.learn.memory.MemoryPersistence
import com.orbit.assistant.core.learn.memory.MemorySource
import com.orbit.assistant.core.learn.memory.MemoryStatus
import com.orbit.assistant.core.learn.memory.MemoryStore
import com.orbit.assistant.skills.PersonalSkillFiles
import com.orbit.assistant.settings.MemorySettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import com.orbit.assistant.settings.ui.models.use

@RunWith(AndroidJUnit4::class)
class MemoryScreenTest {
    @get:Rule(order = Int.MIN_VALUE) val chinese = ChineseUi()

    @get:Rule val compose = createComposeRule()

    private val store = MemoryStore(object : MemoryPersistence {
        override fun load() = emptyList<MemoryItem>()
        override fun save(items: List<MemoryItem>) {}
    }, System::currentTimeMillis, { java.util.UUID.randomUUID().toString() })

    private fun show(opened: MutableList<String>? = null, skills: PersonalSkillFiles? = null) {
        val dir = InstrumentationRegistry.getInstrumentation().targetContext.cacheDir
        val vm = MemoryViewModel(store, MemorySettings(File(dir, "memory-screen-test.json").apply { delete() }), skills,
            CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate))
        compose.setContent {
            MemoryScreen(
                vm, onBack = {},
                webSitesCount = opened?.let { 3 }, onOpenWebSites = { opened?.add("web") },
                routes = opened?.let { 8 }, onOpenRoutes = { opened?.add("routes") },
            )
        }
    }

    @Test fun addEditDeleteRoundTrip() {
        show()
        compose.onNodeWithText("\u624b\u5199\u4e00\u6761").performClick()
        compose.onNodeWithTag("memory-content").performTextInput("\u7528\u6237\u4f4f\u5728\u5f20\u6c5f")
        compose.onNodeWithTag("memory-save").performClick()
        // \u70b9\u4e00\u884c\u5347\u8d77\u64cd\u4f5c\u9762\u677f,\u9009\u300c\u6539\u4e00\u6539\u300d
        compose.onNodeWithText("\u7528\u6237\u4f4f\u5728\u5f20\u6c5f").performClick()
        compose.onNodeWithText("\u6539\u4e00\u6539").performClick()
        compose.onNodeWithTag("memory-content").performTextClearance()
        compose.onNodeWithTag("memory-content").performTextInput("\u7528\u6237\u4f4f\u5728\u5f20\u6c5f\u9ad8\u79d1")
        compose.onNodeWithTag("memory-save").performClick()
        compose.waitForIdle()
        assertEquals("\u7528\u6237\u4f4f\u5728\u5f20\u6c5f\u9ad8\u79d1", store.items.value.single().content)
        compose.onNodeWithText("\u7528\u6237\u4f4f\u5728\u5f20\u6c5f\u9ad8\u79d1").performClick()
        compose.onNodeWithText("\u5220\u9664").performClick()
        compose.waitForIdle()
        assertTrue(store.items.value.isEmpty())
    }

    @Test fun approveProcedure() {
        store.add(MemoryKind.procedure, "\u70b9\u5916\u5356\u5148\u6bd4\u4ef7", emptyList(), MemorySource("user_said", "\u4ee5\u540e\u70b9\u5916\u5356\u5148\u6bd4\u4ef7", atMs = 1)).getOrThrow()
        show()
        compose.onNodeWithTag("segment-Pending").performClick()
        compose.onNodeWithText("\u597d").performClick()
        compose.waitForIdle()
        assertEquals(MemoryStatus.active, store.items.value.single().status)
        // \u6279\u51c6\u540e\u4ece\u300c\u5f85\u786e\u8ba4\u300d\u91cc\u62ff\u8d70,\u51fa\u73b0\u5728\u8bb0\u5fc6\u5217\u8868\u91cc
        compose.onNodeWithText("\u6ca1\u6709\u7b49\u4f60\u786e\u8ba4\u7684\u4e1c\u897f").assertExists()
        compose.onNodeWithTag("segment-Memories").performClick()
        assertEquals(1, compose.onAllNodesWithTag("memory-row").fetchSemanticsNodes().size)
    }

    /** Explicit device smoke test: runs against the public sample repository only when requested. */
    @Test fun liveMarketSkillGoesToPending() {
        org.junit.Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("liveSkillMarket") == "true")
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val files = PersonalSkillFiles(File(context.cacheDir, "market-test-" + java.util.UUID.randomUUID()))
        fun capture(page: String) {
            File(context.cacheDir, "market-$page.png").outputStream().use { output ->
                compose.onRoot().captureToImage().asAndroidBitmap().compress(android.graphics.Bitmap.CompressFormat.PNG, 100, output)
            }
        }
        show(skills = files)
        compose.onNodeWithTag("segment-Skills").performClick()
        compose.onNodeWithText("\u5bfc\u5165\u6280\u80fd").assertExists()
        compose.onNodeWithText("\u6280\u80fd\u5e02\u573a").performScrollTo().performClick()
        val title = "\u4f1a\u8bae\u7eaa\u8981\u8f6c\u884c\u52a8\u6e05\u5355"
        compose.waitUntil(30_000) { compose.onAllNodesWithText(title).fetchSemanticsNodes().isNotEmpty() }
        capture("list")
        compose.onNodeWithText(title).performScrollTo().performClick()
        compose.waitUntil(30_000) { compose.onAllNodesWithText("\u52a0\u5165\u5f85\u786e\u8ba4").fetchSemanticsNodes().isNotEmpty() }
        capture("preview")
        compose.onNodeWithText("\u52a0\u5165\u5f85\u786e\u8ba4").performScrollTo().performClick()
        compose.waitUntil(10_000) { files.pending().size == 1 }
        assertEquals("meeting-action-list", files.pending().single().name)
        assertTrue(files.list().isEmpty())
        compose.onNodeWithText(title).assertExists()
    }

    @Test fun savedDataRowsOpenWebsiteSignInsAndRoutes() {
        val opened = mutableListOf<String>()
        show(opened)
        compose.onNodeWithText("\u8bb0\u5fc6\u4e0e\u6570\u636e").assertExists()
        compose.onNodeWithText("\u7f51\u7ad9\u767b\u5f55").performScrollTo().performClick()
        compose.onNodeWithText("\u8bb0\u4f4f\u7684\u64cd\u4f5c\u8def\u7ebf").performScrollTo().performClick()
        assertEquals(listOf("web", "routes"), opened)
    }
}
