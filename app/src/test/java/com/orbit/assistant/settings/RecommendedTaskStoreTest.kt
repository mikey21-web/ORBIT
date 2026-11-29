package com.orbit.assistant.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class RecommendedTaskStoreTest {
    @get:Rule val tmp = TemporaryFolder()

    private var nextId = 0
    private fun store(name: String = "recommended-tasks.json") =
        RecommendedTaskStore(File(tmp.root, name)) { "id-${nextId++}" }

    @Test fun seedsOnceAndKeepsEditsAcrossReload() {
        val file = File(tmp.root, "recommended-tasks.json")
        val first = RecommendedTaskStore(file) { "id-${nextId++}" }
        first.ensureLoaded { listOf("\u603b\u7ed3\u7fa4\u6d88\u606f" to "\u6253\u5f00\u5fae\u4fe1\uff0c\u603b\u7ed3\u4eca\u5929\u7684\u6d88\u606f\u3002", "  " to " ") }
        assertEquals(listOf("\u603b\u7ed3\u7fa4\u6d88\u606f"), first.tasks.value.map { it.title })
        assertNull(first.update("id-0", "\u603b\u7ed3", "\u6253\u5f00\u5fae\u4fe1\uff0c\u603b\u7ed3\u4eca\u5929\u7684\u6d88\u606f\u3002\n\u5217\u51fa\u8981\u56de\u590d\u7684\u3002"))
        assertNull(first.add("\u53e6\u4e00\u6761", "\u53e6\u4e00\u6761\u63d0\u793a\u8bcd"))
        assertNull(first.delete("id-0"))

        val second = RecommendedTaskStore(file) { "\u65b0\u7684" }
        second.ensureLoaded { listOf("\u4e0d\u8be5\u56de\u6765" to "\u4e0d\u8be5\u56de\u6765") }
        assertEquals(listOf("\u53e6\u4e00\u6761" to "\u53e6\u4e00\u6761\u63d0\u793a\u8bcd"), second.tasks.value.map { it.title to it.prompt })
        assertFalse(file.readText().contains("\u4e0d\u8be5\u56de\u6765"))
        assertFalse(File(tmp.root, "recommended-tasks.json.tmp").exists())
    }

    @Test fun reorderedTasksPersistAndStaleOrdersCannotLoseTasks() {
        val tasks = store()
        tasks.ensureLoaded { listOf("\u4e00" to "\u63d0\u793a\u4e00", "\u4e8c" to "\u63d0\u793a\u4e8c", "\u4e09" to "\u63d0\u793a\u4e09") }
        val original = tasks.tasks.value
        val order = original.map { it.id }.reversed()
        assertNull(tasks.reorder(order))
        val reloaded = store()
        reloaded.ensureLoaded { emptyList() }
        assertEquals(order, reloaded.tasks.value.map { it.id })
        assertEquals(RecommendedTaskError.SaveFailed, tasks.reorder(order.dropLast(1)))
        assertEquals(RecommendedTaskError.SaveFailed, tasks.reorder(listOf(order[0], order[0], order[1])))
        assertEquals(order, tasks.tasks.value.map { it.id })
        val file = File(tmp.root, "recommended-tasks.json")
        assertTrue(file.delete())
        assertTrue(file.mkdir())
        assertEquals(RecommendedTaskError.SaveFailed, tasks.reorder(original.map { it.id }))
        assertEquals(order, tasks.tasks.value.map { it.id })
    }

    @Test fun emptyListStaysEmpty() {
        val file = File(tmp.root, "recommended-tasks.json")
        val first = RecommendedTaskStore(file) { "id" }
        first.ensureLoaded { listOf("\u9ed8\u8ba4" to "\u9ed8\u8ba4\u63d0\u793a\u8bcd") }
        assertNull(first.delete("id"))
        assertEquals("[]", file.readText())

        val second = RecommendedTaskStore(file) { "\u65b0\u7684" }
        second.ensureLoaded { listOf("\u9ed8\u8ba4" to "\u9ed8\u8ba4\u63d0\u793a\u8bcd") }
        assertTrue(second.tasks.value.isEmpty())
        assertFalse(second.unreadable.value)
    }

    @Test fun trimsEndsButKeepsInternalSpacingAndDuplicateTitles() {
        val tasks = store()
        tasks.ensureLoaded { emptyList() }
        assertNull(tasks.add("  \u603b\u7ed3  ", "  \u7b2c\u4e00\u6bb5\n\n\u7b2c\u4e8c\u6bb5  "))
        assertNull(tasks.add("\u603b\u7ed3", "\u53e6\u4e00\u6bb5"))
        assertEquals(listOf("\u603b\u7ed3" to "\u7b2c\u4e00\u6bb5\n\n\u7b2c\u4e8c\u6bb5", "\u603b\u7ed3" to "\u53e6\u4e00\u6bb5"), tasks.tasks.value.map { it.title to it.prompt })
        val reloaded = RecommendedTaskStore(File(tmp.root, "recommended-tasks.json")) { "\u65b0\u7684" }
        reloaded.ensureLoaded { emptyList() }
        assertEquals(tasks.tasks.value, reloaded.tasks.value)
    }

    @Test fun rejectsBlankAndOverlongTextWithoutWriting() {
        val tasks = store()
        tasks.ensureLoaded { emptyList() }
        assertEquals(RecommendedTaskError.BlankTitle, tasks.add("  ", "\u63d0\u793a\u8bcd"))
        assertEquals(RecommendedTaskError.BlankPrompt, tasks.add("\u6807\u9898", " \n "))
        assertEquals(RecommendedTaskError.TooLong, tasks.add("\u6807".repeat(RecommendedTaskStore.TITLE_MAX + 1), "\u63d0\u793a\u8bcd"))
        assertEquals(RecommendedTaskError.TooLong, tasks.add("😀".repeat(RecommendedTaskStore.TITLE_MAX + 1), "\u63d0\u793a\u8bcd"))
        assertNull(tasks.add("😀".repeat(RecommendedTaskStore.TITLE_MAX), "\u77ed"))
        assertEquals(RecommendedTaskError.TooLong, tasks.update("id-0", "\u6807\u9898", "\u5b57".repeat(RecommendedTaskStore.PROMPT_MAX + 1)))
        assertEquals("\u77ed", tasks.tasks.value.single().prompt)
    }

    @Test fun stopsAtTheTaskLimit() {
        val tasks = store()
        tasks.ensureLoaded { emptyList() }
        repeat(RecommendedTaskStore.MAX_TASKS) { assertNull(tasks.add("\u6807\u9898$it", "\u63d0\u793a\u8bcd$it")) }
        assertEquals(RecommendedTaskError.TooMany, tasks.add("\u591a\u4e00\u6761", "\u591a\u4e00\u6761"))
        assertEquals(RecommendedTaskStore.MAX_TASKS, tasks.tasks.value.size)
    }

    @Test fun corruptFileIsKeptUntilTheUserDiscardsIt() {
        val file = File(tmp.root, "recommended-tasks.json")
        file.writeText("{\u4e0d\u662f\u5217\u8868")
        val tasks = RecommendedTaskStore(file) { "id" }
        tasks.ensureLoaded { listOf("\u9ed8\u8ba4" to "\u9ed8\u8ba4\u63d0\u793a\u8bcd") }
        assertTrue(tasks.unreadable.value)
        assertTrue(tasks.tasks.value.isEmpty())
        assertEquals(RecommendedTaskError.Unreadable, tasks.add("\u65b0\u7684", "\u65b0\u7684\u63d0\u793a\u8bcd"))
        assertEquals("{\u4e0d\u662f\u5217\u8868", file.readText())

        assertNull(tasks.discardUnreadable())
        assertFalse(tasks.unreadable.value)
        assertEquals("[]", file.readText())
        val reloaded = RecommendedTaskStore(file) { "\u65b0\u7684" }
        reloaded.ensureLoaded { listOf("\u9ed8\u8ba4" to "\u9ed8\u8ba4\u63d0\u793a\u8bcd") }
        assertTrue(reloaded.tasks.value.isEmpty())
    }

    @Test fun failedSaveLeavesThePreviousListUntouched() {
        val file = File(tmp.root, "recommended-tasks.json")
        val tasks = RecommendedTaskStore(file) { "id-${nextId++}" }
        tasks.ensureLoaded { listOf("\u539f\u6765" to "\u539f\u6765\u7684\u63d0\u793a\u8bcd") }
        assertTrue(file.delete())
        assertTrue(file.mkdir())
        assertEquals(RecommendedTaskError.SaveFailed, tasks.add("\u65b0\u7684", "\u65b0\u7684\u63d0\u793a\u8bcd"))
        assertEquals(listOf("\u539f\u6765"), tasks.tasks.value.map { it.title })
    }
    @Test fun retiredSeedIsRemovedOnlyWhenUntouched() {
        val file = File(tmp.root, "recommended-tasks.json")
        file.writeText(
            """[{"id":"a","title":"\u6574\u7406 PDF \u6458\u8981","prompt":"\u628a\u53d1\u6765\u7684 PDF \u6574\u7406\u6210\u4e00\u6bb5\u6458\u8981"},""" +
                """{"id":"b","title":"\u8ba2\u51e0\u4e2a\u95f9\u949f","prompt":"\u5e2e\u6211\u8ba2\u660e\u5929\u65e9\u4e0a9:40\u30019:50\u300110:00 \u7684\u95f9\u949f"},""" +
                """{"id":"c","title":"\u6211\u81ea\u5df1\u7684\u4efb\u52a1","prompt":"\u628a\u53d1\u6765\u7684 PDF \u6574\u7406\u6210\u4e00\u6bb5\u6458\u8981"}]""",
        )
        val retired = listOf("\u6574\u7406 PDF \u6458\u8981" to "\u628a\u53d1\u6765\u7684 PDF \u6574\u7406\u6210\u4e00\u6bb5\u6458\u8981")
        val tasks = RecommendedTaskStore(file)
        tasks.ensureLoaded(seed = { emptyList() }, retired = { retired })
        // \u6ca1\u52a8\u8fc7\u7684\u4e0b\u7ebf\u793a\u4f8b\u5254\u6389;\u540c\u4e00\u4e2a\u63d0\u793a\u8bcd\u4f46\u6807\u9898\u662f\u7528\u6237\u81ea\u5df1\u5199\u7684,\u7559\u7740
        assertEquals(listOf("\u8ba2\u51e0\u4e2a\u95f9\u949f", "\u6211\u81ea\u5df1\u7684\u4efb\u52a1"), tasks.tasks.value.map { it.title })
        // \u7528\u6237\u52a0\u4e00\u6761\u540e\u5199\u56de\u6587\u4ef6,\u4e0b\u7ebf\u7684\u4e5f\u4e0d\u4f1a\u518d\u51fa\u73b0\u5728\u8bfb\u53d6\u7ed3\u679c\u91cc
        assertNull(tasks.add("\u65b0\u7684", "\u65b0\u7684\u63d0\u793a\u8bcd"))
        val reopened = RecommendedTaskStore(file)
        reopened.ensureLoaded(seed = { emptyList() }, retired = { retired })
        assertEquals(listOf("\u8ba2\u51e0\u4e2a\u95f9\u949f", "\u6211\u81ea\u5df1\u7684\u4efb\u52a1", "\u65b0\u7684"), reopened.tasks.value.map { it.title })
    }

    @Test fun legacyMarkersStayLiteralAndFillInOptInSurvivesReloadAndEdit() {
        val file = File(tmp.root, "tasks.json")
        file.writeText("""[{"id":"old","title":"\u65e7\u4efb\u52a1","prompt":"\u4fdd\u7559{{\u539f\u6837}}"}]""")
        val tasks = RecommendedTaskStore(file)
        tasks.ensureLoaded { emptyList() }
        assertFalse(tasks.tasks.value.single().fillIn)
        assertNull(tasks.add("\u6574\u7406\u9700\u6c42", "\u67e5\u770b{{\u8054\u7cfb\u4eba}}", fillIn = true))
        val id = tasks.tasks.value.last().id
        assertNull(tasks.update(id, "\u6574\u7406\u65b0\u9700\u6c42", "\u67e5\u770b{{\u8054\u7cfb\u4eba}}\u7684\u8fd1\u671f\u6d88\u606f"))
        val reopened = RecommendedTaskStore(file).also { it.ensureLoaded { emptyList() } }
        assertFalse(reopened.tasks.value.first().fillIn)
        assertTrue(reopened.tasks.value.last().fillIn)
        assertEquals(tasks.tasks.value, reopened.tasks.value)
        assertNull(reopened.update(id, "\u666e\u901a\u4efb\u52a1", "\u67e5\u770b{{\u8054\u7cfb\u4eba}}", fillIn = false))
        assertFalse(reopened.tasks.value.last().fillIn)
    }

    @Test fun tooManyFieldsDoNotOverwriteStoredTasks() {
        val tasks = store()
        tasks.ensureLoaded { emptyList() }
        assertNull(tasks.add("\u5df2\u6709", "{{\u8054\u7cfb\u4eba}}", fillIn = true))
        val before = tasks.tasks.value
        val prompt = (1..TaskTemplate.MAX_FIELDS + 1).joinToString { "{{\u5b57\u6bb5$it}}" }
        assertEquals(RecommendedTaskError.TooManyFields, tasks.add("\u65b0\u589e", prompt, fillIn = true))
        assertEquals(RecommendedTaskError.TooManyFields, tasks.update(before.single().id, "\u66f4\u6539", prompt))
        assertEquals(before, tasks.tasks.value)
        assertNull(tasks.add("\u666e\u901a\u6587\u5b57", prompt))
    }

}
